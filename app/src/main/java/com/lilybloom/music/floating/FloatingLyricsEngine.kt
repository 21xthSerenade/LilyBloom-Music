package com.lilybloom.music.floating

import android.animation.Animator
import android.animation.AnimatorListenerAdapter
import android.animation.ValueAnimator
import android.content.ComponentName
import android.content.Context
import android.content.res.Configuration
import android.graphics.Bitmap
import android.graphics.BlurMaskFilter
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
import android.text.TextPaint
import android.text.TextUtils
import android.text.style.BackgroundColorSpan
import android.text.style.CharacterStyle
import android.text.style.MaskFilterSpan
import android.text.style.RelativeSizeSpan
import android.text.style.TypefaceSpan
import android.text.style.UnderlineSpan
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
import com.lilybloom.music.data.lyrics.LyricMotionStyle
import com.lilybloom.music.data.lyrics.lyricMotionWordColor
import com.lilybloom.music.data.lyrics.rustTokenColor
import com.lilybloom.music.data.lyrics.rustTokens
import com.lilybloom.music.data.lyrics.sampleLyricMotion
import com.lilybloom.music.data.lyrics.sampleLyricMotionChar
import com.lilybloom.music.data.lyrics.syntheticLyricLineEndMs
import com.lilybloom.music.data.lyrics.syntheticLyricWords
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
import kotlin.math.ceil
import kotlin.math.cos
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
    // Whether the in-popup lyric motion dropdown stands open. The
    // settings body is rebuilt wholesale on every edit, so the
    // open state lives here rather than in the views and survives
    // a rebuild; closing the panel folds it away with the panel.
    private var motionStyleDropdownExpanded = false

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
        boundaryArmedEligible = null
        boundaryAnticipationArmed = false
        refresh()
    }
    private val lyricAnticipation = Runnable { startLyricRoll() }
    // The next word onset under a motion style, armed on its own
    // timestamp the way the line boundary is. The karaoke poll
    // alone quantises an onset to its fifty-millisecond interval,
    // so the staging landed up to a poll after the word however
    // exact the lyric clock was; this timer paints the onset pose
    // when the word lands and the poll carries the release from
    // there. One timer, re-armed per word, never a frame clock.
    private var motionOnsetKey: String? = null
    private var motionOnsetUptimeMs = 0L
    private val motionWordOnset = Runnable {
        motionOnsetKey = null
        refresh()
    }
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
    // The lyric clock, ambient's shape: one anchored sample
    // extrapolated by the wall clock, the way the lock screen's
    // snapshot positionAt runs, instead of a fresh playhead
    // sample read on every poll. A live sample arrives in
    // chunks and can sit a beat behind the song, so a sweep
    // painted straight off it steps unevenly and a boundary
    // computed from it lands late, then the swap itself waits
    // for a later sample to cross the timestamp. The anchored
    // clock advances smoothly and crosses every timestamp on
    // its own, exactly as ambient's does. It is not left to
    // drift: each poll's sample is compared against it, a seek
    // or a stall re-anchors it at once, and a small standing
    // offset is slewed away a quarter at a time, never enough
    // in one poll to run the words backwards.
    private var lyricAnchorPositionMs = -1L
    private var lyricAnchorUptimeMs = 0L
    private var lyricAnchorMediaId: String? = null
    private var lyricAnchorSpeed = 1f
    // The last playhead sample and when it last moved, so a
    // stall is told apart from a chunky sample: a sample
    // frozen while the song claims to play is buffering, and
    // the clock freezes with it instead of running ahead and
    // snapping back when the drift bound catches it.
    private var lastClockSampleMs = -1L
    private var lastClockSampleAtMs = 0L
    private var lyricClockStalled = false
    private var playPauseKey: String? = null

    // The filtered lyric lines for the current ask, kept rather
    // than rebuilt on every poll: the blank-line filter and the
    // index wrapping allocated a fresh list twenty times a
    // second for words that had not moved, in the same frames
    // the sweep was trying to land in. Keyed by the ask and the
    // source list's identity, so new words under the same ask
    // (embedded plain displaced by synced) still land at once.
    private var filteredLinesAskKey: String? = null
    private var filteredLinesSource: List<LyricLine>? = null
    private var filteredLines: List<IndexedValue<LyricLine>> = emptyList()
    private var filteredLinesSorted = true
    private var filteredLinesTimed = false

    // What the lyric window last painted around the sung line.
    // A sweep repaint moves only the light inside the sung row;
    // the context rows, their blur and the row layout stand
    // until the centre, the row count or the ask actually
    // moves, so a bucket repaint never relayouts the card or
    // redraws a blurred row for words that have not moved.
    private var paintedCentre = Int.MIN_VALUE
    private var paintedTotalLines = -1
    private var paintedAskKey: String? = null
    private var laidOutTotalLines = -1
    private var laidOutCounts: Pair<Int, Int> = 0 to 0

    // The sung line's and its conversion's karaoke text, kept
    // as one spannable per line and re-spanned in place as the
    // light travels. Setting a fresh spannable on the row for
    // every quarter-character bucket asked the whole overlay
    // window for layout again, twenty times a second, and the
    // traversal remeasured every row, blurred context included,
    // in the frame the sweep was meant to land in. Colour spans
    // do not move a glyph, so the standing layout is already
    // right; only the row's own invalidate is owed.
    private var sungSpannable: SpannableString? = null
    private var sungSpannableText: String? = null
    // The motion style the standing spannable was built for: a style
    // change can move glyphs (monospace, scale), so it rebuilds the
    // spannable and asks for layout once, where a sweep bucket does not.
    private var sungSpannableStyle: LyricMotionStyle? = null
    private var subSpannable: SpannableString? = null
    private var subSpannableText: String? = null

    // Whether the armed boundary was posted for a window at
    // rest, so a poll that computes the same boundary for the
    // same eligibility leaves the timers standing, ambient's
    // early return, instead of removing and reposting them
    // twenty times a second.
    private var boundaryArmedEligible: Boolean? = null
    private var boundaryAnticipationArmed = false

    // When the poll was due, so the next one is posted a fixed
    // interval after the last due time rather than after the
    // refresh finished: postDelayed from the end of the work
    // made the true period the interval plus the work, and the
    // phase drifted later against the song all line long.
    private var pollScheduledAtMs = 0L

    // The track and length the lyrics lookup was last checked
    // under, so the poll does not rebuild the ask key and
    // re-ask the cache twenty times a second. A track change, a
    // duration landing, a settings change (which asks directly)
    // and a reopen (which forces) are the moments the answer
    // can change, and each still asks.
    private var lastFetchCheckKey: String? = null

    // The karaoke sweep runs on the ambient engine, the one
    // already proven smooth on the lock screen: the 50ms poll
    // (KARAOKE_POLL_MS, ambient's KARAOKE_TICK_MS), the lit
    // fraction bucketed to the quarter character ambient's
    // render key carries, and the position read off an anchored
    // clock extrapolated by the wall, ambient's positionAt,
    // rather than off a fresh playhead sample. No frame clock
    // and no monotonic clamp between the clock and the spans:
    // the frame clock final26 added painted every vsync and
    // clamped the displayed position to never pass a target
    // re-anchored from a fresh sample every poll, so a sample
    // landing behind the trajectory froze the light until the
    // song caught up and the next sample released it in a
    // burst. That freeze and burst, twenty times a second, is
    // the jitter that survived the frame clock. What still
    // separated this card from ambient after that was the cost
    // of each bucket repaint and the sample it was painted
    // from: a fresh spannable set on the sung row relayouted
    // the whole wrap-content overlay and redrew the blurred
    // context rows with it, where ambient's fixed slots in a
    // plain hardware-accelerated window redraw the sung row's
    // node alone, and a chunky live sample stepped the light
    // unevenly where ambient's extrapolated clock runs smooth.
    // The spans now move in place on the standing text, the
    // context rows stand until the window itself moves, and
    // the clock above is ambient's.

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
            // A fixed cadence from the last due time, not from
            // whenever the refresh happened to finish, so the
            // karaoke pace is a true 50ms and its phase holds
            // against the song instead of drifting later by the
            // refresh's own cost on every poll. A beat already
            // missed outright is skipped, never made up in a
            // burst of back-to-back refreshes.
            val now = SystemClock.uptimeMillis()
            var nextAtMs = pollScheduledAtMs + interval
            if (nextAtMs <= now) nextAtMs = now + interval
            pollScheduledAtMs = nextAtMs
            handler.postAtTime(this, nextAtMs)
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
        // The shared motion style, watched like every other setting
        // that restyles this card: without a collector the popup
        // only noticed a change when a later poll happened to
        // repaint, and a paused or settled line could keep the old
        // staging until the popup was reopened.
        scope.launch {
            AppSettings.lyricMotionStyle.collect { onMotionStyleChanged() }
        }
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
        pollScheduledAtMs = SystemClock.uptimeMillis()
        handler.post(poll)
        refresh()
    }

    fun destroy() {
        destroyed = true
        handler.removeCallbacks(poll)
        handler.removeCallbacks(lyricBoundary)
        handler.removeCallbacks(motionWordOnset)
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
            // No permanent hardware layer. One lived here from
            // birth so the fold could composite a standing
            // picture, but a hardware layer re-rasters its
            // whole subtree into its texture on any invalidate
            // inside it, so every karaoke paint, every seek
            // tick and every roll frame redrew the blurred
            // context rows and the blurred cover along with
            // the sung line: the card paid a full-card raster
            // for a one-row change, many times a second, which
            // is the lag ambient never had. Ambient runs in a
            // plain hardware-accelerated window, as this
            // overlay now does too (FLAG_HARDWARE_ACCELERATED
            // in overlayParams): each view keeps its own
            // render node, a sweep invalidate redraws only the
            // sung row, and the blurred rows' nodes stand
            // untouched. The layer is borrowed for the fold
            // alone, in animatePopupTransition, where the
            // whole card really is one picture fading, and
            // handed back the moment the card rests.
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
        laidOutTotalLines = -1
        paintedCentre = Int.MIN_VALUE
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
        // Pools only grow, so a card that already holds enough
        // rows owes nothing here. Asked before the palette and
        // the typeface are resolved: resolving the face reads
        // the font preferences back, and doing it on every
        // sweep repaint put preference reads and a file check
        // in the frame the light was meant to move in.
        if (previousLyricViews.size >= before &&
            nextLyricViews.size >= after
        ) {
            return
        }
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
        // The split for a row count already laid out stands:
        // the pools only grow and the visibilities are already
        // this count's, so re-asking on a sweep repaint would
        // walk every row for a layout that has not moved.
        if (totalLines == laidOutTotalLines) return laidOutCounts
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
        laidOutTotalLines = totalLines
        laidOutCounts = before to after
        return laidOutCounts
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
     * is frozen; and the card borrows a hardware layer for the
     * fold alone inside its hardware-accelerated window, so
     * each frame composites the standing picture at a new
     * alpha instead of redrawing blurred rows and cover. The
     * layer comes off again as the card lands, because at rest
     * it would make every karaoke paint re-raster the whole
     * card (see buildPopup). The fade carries no scale and no
     * elevation change (the card has none). The window is
     * removed immediately in the end listener, after the final
     * frame has set alpha to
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
        // The fold's layer, borrowed for the fade alone and
        // handed back in the end listener below. On an open
        // the raster lands while the card is still unseen or
        // near alpha zero; on a close it is the same one
        // full-card draw the sweep used to pay every paint.
        root.setLayerType(View.LAYER_TYPE_HARDWARE, null)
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
                    // At rest the layer goes: the sweep paints
                    // into plain render nodes from here, as
                    // ambient does. On a close this lands after
                    // the window is removed below, still in
                    // this frame, so nothing presents without
                    // it mid-fade.
                    if (opening) {
                        root.setLayerType(View.LAYER_TYPE_NONE, null)
                    }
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
                        root.setLayerType(View.LAYER_TYPE_NONE, null)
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
            motionStyleDropdownExpanded = false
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
        cancelLyricLineTransition()
        // No transform or panel reset around the removal, for the
        // same reason as the fold's end: the next open resets
        // everything before the window is added again. Immediate,
        // so a reopen in the next frame cannot add a window whose
        // asynchronous removal is still queued behind it.
        removeWindow(popupRoot, popupAdded, immediate = true)
        popupAdded = false
        popupRoot?.setLayerType(View.LAYER_TYPE_NONE, null)
    }

    private fun showSettingsPanel(show: Boolean) {
        settingsOpen = show
        if (!show) motionStyleDropdownExpanded = false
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

        // Lyric motion: the shared style, picked from a dropdown
        // that opens its list inline in this scroll. The choice is
        // the one every lyric surface reads, so it restyles the
        // popup behind this panel the moment it lands.
        body.addView(settingsLabel(palette, R.string.lyric_motion_style))
        body.addView(settingsNote(palette, R.string.lyric_motion_style_subtitle))
        body.addView(motionStyleDropdown(palette))
        if (motionStyleDropdownExpanded) {
            body.addView(motionStyleDropdownList(palette))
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
        // The unfilled track too: left unset it wore the platform accent,
        // green in light theme, unlike every other slider in the app.
        progressBackgroundTintList =
            android.content.res.ColorStateList.valueOf(palette.muted)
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

    /**
     * The lyric motion dropdown's head: a rounded row naming the
     * standing style, chevron at its right, opening the inline
     * list under it. It wears the panel's own choice fill with a
     * rim, brighter while open and under liquid glass, the way
     * the card itself takes its rim.
     */
    private fun motionStyleDropdown(palette: FloatingPalette): LinearLayout {
        val current = AppSettings.lyricMotionStyle.value
        val expanded = motionStyleDropdownExpanded
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            tag = MOTION_DROPDOWN_TAG
            setPadding(dp(12f), 0, dp(12f), 0)
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14f).toFloat()
                setColor(
                    ColorUtils.setAlphaComponent(palette.onBackground, 28),
                )
                setStroke(
                    dp(1f),
                    ColorUtils.setAlphaComponent(
                        palette.onBackground,
                        if (expanded || AppSettings.liquidGlass.value) 90 else 36,
                    ),
                )
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(48f),
            ).apply { bottomMargin = dp(6f) }
            contentDescription = context.getString(R.string.lyric_motion_style) +
                ": " + context.getString(current.motionStyleLabelRes())
            setOnClickListener {
                motionStyleDropdownExpanded = !motionStyleDropdownExpanded
                rebuildSettingsPanel()
                if (motionStyleDropdownExpanded) {
                    scrollMotionDropdownIntoView()
                }
            }
        }
        row.addView(
            TextView(context).apply {
                text = context.getString(current.motionStyleLabelRes())
                setTextColor(palette.onBackground)
                textSize = 15f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
                )
            },
        )
        row.addView(
            TextView(context).apply {
                text = if (expanded) "▴" else "▾"
                setTextColor(palette.muted)
                textSize = 15f
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    dp(24f), ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            },
        )
        return row
    }

    /**
     * Every motion style, opened inline under the dropdown head
     * inside the settings scroll: one rounded sheet in the
     * panel's quieter choice fill, the standing style held in
     * the stronger fill with its check. A tap writes the shared
     * setting, whose collector restyles the popup at once, then
     * folds the list and rebuilds so the head names the pick.
     */
    private fun motionStyleDropdownList(palette: FloatingPalette): LinearLayout {
        val current = AppSettings.lyricMotionStyle.value
        val list = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(6f), dp(6f), dp(6f), dp(6f))
            background = GradientDrawable().apply {
                shape = GradientDrawable.RECTANGLE
                cornerRadius = dp(14f).toFloat()
                setColor(
                    ColorUtils.setAlphaComponent(palette.onBackground, 14),
                )
                if (AppSettings.liquidGlass.value) {
                    setStroke(
                        dp(1f),
                        ColorUtils.setAlphaComponent(palette.onBackground, 90),
                    )
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { bottomMargin = dp(6f) }
        }
        for (style in LyricMotionStyle.entries) {
            list.addView(
                motionStyleDropdownRow(palette, style, style == current),
            )
        }
        return list
    }

    private fun motionStyleDropdownRow(
        palette: FloatingPalette,
        style: LyricMotionStyle,
        selected: Boolean,
    ): LinearLayout {
        val row = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(dp(10f), 0, dp(10f), 0)
            if (selected) {
                background = GradientDrawable().apply {
                    shape = GradientDrawable.RECTANGLE
                    cornerRadius = dp(10f).toFloat()
                    setColor(
                        ColorUtils.setAlphaComponent(palette.onBackground, 36),
                    )
                }
            }
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT, dp(40f),
            )
            contentDescription = context.getString(style.motionStyleLabelRes())
            setOnClickListener {
                AppSettings.setLyricMotionStyle(style)
                motionStyleDropdownExpanded = false
                rebuildSettingsPanel()
                scrollMotionDropdownIntoView()
            }
        }
        row.addView(
            TextView(context).apply {
                text = context.getString(style.motionStyleLabelRes())
                setTextColor(palette.onBackground)
                textSize = 15f
                typeface = Typeface.create(
                    Typeface.DEFAULT,
                    if (selected) Typeface.BOLD else Typeface.NORMAL,
                )
                maxLines = 1
                ellipsize = TextUtils.TruncateAt.END
                layoutParams = LinearLayout.LayoutParams(
                    0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f,
                )
            },
        )
        // The check's seat is kept on every row, filled only on
        // the standing style, so the names hold one left edge.
        row.addView(
            TextView(context).apply {
                text = if (selected) "✓" else ""
                setTextColor(palette.onBackground)
                textSize = 15f
                typeface = Typeface.create(Typeface.DEFAULT, Typeface.BOLD)
                gravity = Gravity.CENTER
                layoutParams = LinearLayout.LayoutParams(
                    dp(24f), ViewGroup.LayoutParams.WRAP_CONTENT,
                )
            },
        )
        return row
    }

    /**
     * Brings the dropdown head to the top of the settings scroll
     * after a rebuild, so the opened list, or the folded row
     * naming the new style, is what the eye lands on instead of
     * wherever the taller or shorter body clamped the scroll.
     */
    private fun scrollMotionDropdownIntoView() {
        val scroll = settingsScroll ?: return
        scroll.post {
            val head = settingsBody()
                ?.findViewWithTag<View>(MOTION_DROPDOWN_TAG)
                ?: return@post
            scroll.smoothScrollTo(0, (head.top - dp(8f)).coerceAtLeast(0))
        }
    }

    /** The style's name, the same words the Settings page picker uses. */
    private fun LyricMotionStyle.motionStyleLabelRes(): Int = when (this) {
        LyricMotionStyle.KaraokeSweep -> R.string.lyric_motion_karaoke_sweep
        LyricMotionStyle.WordRise -> R.string.lyric_motion_word_rise
        LyricMotionStyle.Wave -> R.string.lyric_motion_wave
        LyricMotionStyle.Zoom -> R.string.lyric_motion_zoom
        LyricMotionStyle.Blur -> R.string.lyric_motion_blur
        LyricMotionStyle.Glitch -> R.string.lyric_motion_glitch
        LyricMotionStyle.Bounce -> R.string.lyric_motion_bounce
        LyricMotionStyle.Typewriter -> R.string.lyric_motion_typewriter
        LyricMotionStyle.Flip -> R.string.lyric_motion_flip
        LyricMotionStyle.Rotate -> R.string.lyric_motion_rotate
        LyricMotionStyle.WordScale -> R.string.lyric_motion_word_scale
        LyricMotionStyle.WordColor -> R.string.lyric_motion_word_color
        LyricMotionStyle.Underline -> R.string.lyric_motion_underline
        LyricMotionStyle.Float -> R.string.lyric_motion_float
        LyricMotionStyle.Particles -> R.string.lyric_motion_particles
        LyricMotionStyle.BeatShake -> R.string.lyric_motion_beat_shake
        LyricMotionStyle.SplitLetters -> R.string.lyric_motion_split_letters
        LyricMotionStyle.CodeEditor -> R.string.lyric_motion_code_editor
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

    /**
     * The shared motion style changed, wherever it was picked: the
     * floating settings, the player's grid or the video studio. The
     * standing spannable was built for the old style, the render key
     * buckets the old staging, and a settled line may not repaint on
     * its own for a long while, so all three are dropped and the
     * sung row is restyled in this same turn, without the popup
     * being reopened. A collapse in flight keeps its frozen frame
     * and takes the new style on the next open, like every other
     * appearance change.
     */
    private fun onMotionStyleChanged() {
        if (destroyed) return
        sungSpannable = null
        sungSpannableText = null
        sungSpannableStyle = null
        subSpannable = null
        subSpannableText = null
        lyricRenderKey = ""
        if (popupClosing) {
            popupStyleDirty = true
            return
        }
        lyricView?.requestLayout()
        lyricView?.invalidate()
        refresh()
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
        // Asked when the answer can have changed: a new track,
        // or a duration landing a beat after it (or a lookup
        // that missed under a shorter length) asked again under
        // the length now known instead of waiting for the next
        // track. Between those moments the ask key, the source
        // set and the cache answer are the same as last poll's,
        // and rebuilding them twenty times a second only taxed
        // the frames the sweep lands in. A settings change and
        // a reopen ask directly, outside this guard.
        val fetchCheckKey = "$mediaId|$durationMs"
        if (trackChanged || fetchCheckKey != lastFetchCheckKey) {
            lastFetchCheckKey = fetchCheckKey
            fetchLyricsIfNeeded(currentSong)
        }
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
        // Written only on a real change. This refresh runs on
        // the karaoke poll, twenty times a second while a line
        // sweeps, and re-setting the same title, artist or icon
        // invalidates those views and asks for layout on every
        // poll for words that have not moved, dirtying the
        // card in the same frames the sweep is trying to land
        // in. Ambient's tick only ever writes what the second
        // changed; the header here now does the same.
        val titleText = currentSong?.title
            ?: context.getString(R.string.widget_nothing_played)
        if (titleView?.text?.toString() != titleText) {
            titleView?.text = titleText
        }
        val artistText = currentSong?.artist.orEmpty()
        if (artistView?.text?.toString() != artistText) {
            artistView?.text = artistText
        }
        val artistVisibility =
            if (currentSong?.artist.isNullOrBlank()) View.GONE else View.VISIBLE
        if (artistView?.visibility != artistVisibility) {
            artistView?.visibility = artistVisibility
        }
        val toggleKey = "$playing|${palette.onBackground}"
        if (toggleKey != playPauseKey) {
            playPauseKey = toggleKey
            playPauseButton?.apply {
                setImageResource(MediaWidgetSnapshot.toggleIconRes(playing))
                contentDescription = context.getString(
                    MediaWidgetSnapshot.toggleLabelRes(playing),
                )
                setColorFilter(palette.onBackground)
            }
        }
        val sampledMs = if (scrubbing && durationMs > 0L) {
            (scrubFraction * durationMs).toLong()
        } else {
            livePositionMs()
        }
        // The words, the seek bar and the times all read the
        // anchored clock while the song plays, so the three can
        // never disagree about where the song is, and none of
        // them steps with a chunky sample. A scrub reads the
        // finger, and the first refresh after it re-anchors the
        // clock on wherever the song landed.
        val positionMs = if (scrubbing) {
            sampledMs
        } else {
            lyricClockPositionMs(sampledMs, mediaId)
        }
        if (!scrubbing) {
            seekView?.let { seek ->
                val raw = if (durationMs > 0L) {
                    (positionMs.toFloat() / durationMs).coerceIn(0f, 1f)
                } else {
                    0f
                }
                // Quantised to the thumb's own pixel steps: a
                // poll advances the song a fraction of a pixel,
                // and invalidating the bar for a thumb that has
                // not visibly moved forced a frame production
                // even on polls where the sweep bucket stood.
                val steps = seek.width.takeIf { it > 0 }?.toFloat()
                seek.fraction = if (steps != null) {
                    (raw * steps).roundToInt() / steps
                } else {
                    raw
                }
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

    private fun anchorLyricPosition(
        positionMs: Long,
        mediaId: String?,
        nowUptimeMs: Long = SystemClock.uptimeMillis(),
        speed: Float = playbackSpeed(),
    ) {
        lyricAnchorPositionMs = positionMs
        lyricAnchorUptimeMs = nowUptimeMs
        lyricAnchorMediaId = mediaId
        lyricAnchorSpeed = speed
    }

    /**
     * Where the song is on the lyric clock: the anchored sample
     * extrapolated by the wall at the playback speed, ambient's
     * positionAt in this card. The fresh sample each poll
     * brings is the clock's correction, not its reading: a
     * sample far from the clock is a seek, a stall or a tempo
     * change and re-anchors it in this same refresh, while a
     * small standing offset, the playhead's own chunkiness, is
     * slewed away a quarter at a time. A quarter of the largest
     * offset the slew accepts is still less than one poll's
     * advance, so the words never run backwards, and the clock
     * settles onto the playhead within a few polls instead of
     * stepping with every sample the way it did when each poll
     * re-anchored outright. Paused, there is nothing to
     * extrapolate: the sample stands, and the anchor follows it
     * so a resume starts from the frozen place. A sample frozen
     * while the song claims to play is a stall, and the clock
     * freezes where it stands rather than running ahead of a
     * silent song and snapping back; when the sample moves
     * again the slew walks the clock back onto it.
     */
    private fun lyricClockPositionMs(sampleMs: Long, mediaId: String?): Long {
        val now = SystemClock.uptimeMillis()
        val speed = playbackSpeed()
        if (sampleMs != lastClockSampleMs) {
            lastClockSampleMs = sampleMs
            lastClockSampleAtMs = now
            if (lyricClockStalled &&
                mediaId != null && mediaId == lyricAnchorMediaId
            ) {
                // The song moves again: the frozen clock starts
                // from where it froze, at this instant, and the
                // slew below walks it back onto the playhead.
                anchorLyricPosition(
                    lyricAnchorPositionMs, mediaId, now, speed,
                )
            }
            lyricClockStalled = false
        }
        if (!playing || mediaId == null || lyricAnchorPositionMs < 0L ||
            lyricAnchorMediaId != mediaId || speed != lyricAnchorSpeed
        ) {
            anchorLyricPosition(sampleMs, mediaId, now, speed)
            return sampleMs
        }
        val extrapolatedMs = lyricAnchorPositionMs +
            ((now - lyricAnchorUptimeMs).coerceAtLeast(0L) * speed)
                .roundToLong()
        if (lyricClockStalled) {
            // Frozen where the stall caught it: the anchor
            // stands and nothing extrapolates past it.
            return lyricAnchorPositionMs.coerceAtLeast(0L)
        }
        if (now - lastClockSampleAtMs > LYRIC_CLOCK_STALL_MS) {
            lyricClockStalled = true
            anchorLyricPosition(extrapolatedMs, mediaId, now, speed)
            return extrapolatedMs.coerceAtLeast(0L)
        }
        val driftMs = sampleMs - extrapolatedMs
        if (abs(driftMs) > LYRIC_CLOCK_DRIFT_MS) {
            anchorLyricPosition(sampleMs, mediaId, now, speed)
            return sampleMs
        }
        if (abs(driftMs) > LYRIC_CLOCK_SLEW_MIN_MS) {
            val correctionMs = driftMs / 4L
            lyricAnchorPositionMs += correctionMs
            return (extrapolatedMs + correctionMs).coerceAtLeast(0L)
        }
        return extrapolatedMs.coerceAtLeast(0L)
    }

    private fun playbackSpeed(): Float =
        controller?.playbackParameters?.speed?.takeIf { it > 0f } ?: 1f

    private fun paintTimes(positionMs: Long? = null) {
        val position = positionMs ?: if (scrubbing && durationMs > 0L) {
            (scrubFraction * durationMs).toLong()
        } else {
            livePositionMs()
        }
        // Once a second in truth, though asked on every poll:
        // the same guard as the header, so the times do not
        // invalidate their row twenty times for one change.
        val elapsedText = formatTime(position)
        if (elapsedView?.text?.toString() != elapsedText) {
            elapsedView?.text = elapsedText
        }
        val remainingText = if (durationMs > 0L) {
            "-" + formatTime((durationMs - position).coerceAtLeast(0L))
        } else {
            ""
        }
        if (remainingView?.text?.toString() != remainingText) {
            remainingView?.text = remainingText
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

    /**
     * The ask's sung lines, blank gaps dropped and each line's
     * original index kept for the conversion lookup, built once
     * per answer instead of on every poll. The source list's
     * identity is part of the key: words replaced under the
     * same ask are a new list and rebuild at once, while the
     * same list standing through a whole song is filtered the
     * once. Whether the lines run in timestamp order and
     * whether any is timed at all are settled here too, so the
     * poll never rescans the song to learn either.
     */
    private fun filteredLines(
        askKey: String?,
    ): List<IndexedValue<LyricLine>> {
        val source = askKey?.let { linesByAsk[it] }
        if (askKey == filteredLinesAskKey &&
            source === filteredLinesSource
        ) {
            return filteredLines
        }
        val filtered = source
            ?.withIndex()
            ?.filter { it.value.text.isNotBlank() }
            .orEmpty()
        filteredLinesAskKey = askKey
        filteredLinesSource = source
        filteredLines = filtered
        filteredLinesTimed = filtered.any { it.value.timeMs > 0L }
        filteredLinesSorted = filtered.zipWithNext().all { (a, b) ->
            a.value.timeMs <= b.value.timeMs
        }
        return filtered
    }

    /**
     * The last line whose timestamp the song has reached, by
     * binary search over the sorted lines instead of a scan
     * from the top of the song on every poll. Lines a provider
     * handed back out of order keep the old scan, whose answer
     * does not assume an order the words never promised.
     */
    private fun currentLineIndex(
        lines: List<IndexedValue<LyricLine>>,
        sungAtMs: Long,
    ): Int {
        if (!filteredLinesSorted) {
            return lines.indexOfLast { it.value.timeMs <= sungAtMs }
        }
        var low = 0
        var high = lines.size
        while (low < high) {
            val mid = (low + high) / 2
            if (lines[mid].value.timeMs <= sungAtMs) {
                low = mid + 1
            } else {
                high = mid
            }
        }
        return low - 1
    }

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
        val lines = filteredLines(askKey)
        if (lines.isEmpty() || !filteredLinesTimed) {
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
            // The window painted nothing around a sung line, so
            // the next timed paint refills its context outright.
            paintedCentre = Int.MIN_VALUE
            return
        }
        val sungAtMs = positionMs + AppSettings.lyricsOffsetMs.value
        var current = currentLineIndex(lines, sungAtMs)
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
        // The shared motion style stages this row too. It changes only
        // how the sung line is spanned, never the poll, the boundary
        // timers or the roll: those keep their own clocks untouched.
        val motionStyle = AppSettings.lyricMotionStyle.value
        val sweep = sung.isWordSynced || sung.timingSource?.isWordSynced == true
        // A line-synced line under a motion style gets words shared out
        // over its span, the same sharing the player and the video
        // painter use, so the style has words to stage.
        val sungEffective = if (
            motionStyle != LyricMotionStyle.KaraokeSweep && sung.words.isEmpty()
        ) {
            // A stated line end is the span the words were sung
            // over. An inferred one is not: the silence before the
            // next line is not singing, and sharing it out over the
            // words pushed every word after the first behind the
            // voice. The inferred span is capped at a slow singing
            // rate for the line's length, so the staging finishes
            // with the words and rests through the silence instead.
            val statedEnd = sung.sungUntilMs?.takeIf { it > sung.timeMs }
            val inferredEnd = lines.getOrNull(current + 1)?.value?.timeMs
                ?.takeIf { it > sung.timeMs }
                ?: (sung.timeMs + 4_000L)
            val end = statedEnd ?: minOf(
                inferredEnd,
                syntheticLyricLineEndMs(sung.text, sung.timeMs, null),
            )
            sung.copy(words = syntheticLyricWords(sung.text, sung.timeMs, end))
        } else {
            sung
        }
        scheduleMotionWordOnset(askKey, sungEffective, motionStyle, sungAtMs)
        val motionSweep = sweep || motionStyle != LyricMotionStyle.KaraokeSweep
        val revealed = if (motionSweep) {
            sungEffective.revealedChars(sungAtMs)
        } else {
            -1f
        }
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
        // Ambient's render key, bucket for bucket: the line, the
        // centre, the row count, the conversion, and the lit
        // fraction bucketed to the quarter character it has
        // reached, the small line's fraction riding along so its
        // proportional sweep repaints on the same polls. The
        // poll is the sweep's pace, exactly as on the lock
        // screen, and a poll whose bucket has not moved paints
        // nothing at all. An emptied key is a forced repaint, a
        // style, font, scroll or fresh-words change, and those
        // refill the whole window below.
        val forced = lyricRenderKey.isEmpty()
        // A motion style moves between quarter-character buckets, so
        // its key buckets the poll itself while the line is sung: the
        // same fifty-millisecond pace, painting spans only, and a poll
        // outside the line still paints nothing.
        val motionBucket = if (
            motionStyle != LyricMotionStyle.KaraokeSweep &&
            sungAtMs >= sung.timeMs && sungAtMs < sungEffective.endMs + 700L
        ) {
            sungAtMs / KARAOKE_POLL_MS
        } else {
            -1L
        }
        // The number of words already started rides in the key: an
        // onset that lands inside the standing poll bucket, which
        // the onset timer exists to paint, would otherwise compute
        // the same key as the poll before it and be swallowed.
        val wordsStarted = sungEffective.words.count { sungAtMs >= it.startMs }
        val key = "window|$askKey|$lyricMode|$current|$centre|$totalLines|${sung.text}|" +
            "$motionStyle|$motionBucket|$wordsStarted|" +
            "${revealed.toInt()}|${((revealed % 1f) * 4f).toInt()}|" +
            "${sub?.text}|${subRevealed.toInt()}|" +
            "${((subRevealed % 1f) * 4f).toInt()}"
        if (key == lyricRenderKey) return
        lyricRenderKey = key
        // The context rows and the row layout move only when
        // the window itself does. A sweep bucket repaint, the
        // common case twenty times a second, leaves the blurred
        // rows standing untouched, blur and all, and pays for
        // the sung row alone, the way ambient's fixed slots do.
        val windowMoved = forced || centre != paintedCentre ||
            totalLines != paintedTotalLines || askKey != paintedAskKey
        if (windowMoved) {
            val (beforeCount, afterCount) = layoutLyricRows(totalLines)
            // Above the resting row, oldest first, ending with
            // the line directly before it. Rows past the song's
            // start stay empty and keep their height, so the
            // resting row holds from the first line on and the
            // window does not jump as the song gets under way.
            val firstShown = previousLyricViews.size - beforeCount
            for (index in 0 until beforeCount) {
                previousLyricViews[firstShown + index].setContextText(
                    lines.getOrNull(centre - beforeCount + index)
                        ?.value?.text.orEmpty(),
                )
            }
            // Below the sung line and its conversion, in order.
            // Rows past the song's end stay empty and keep their
            // height, so the resting row never shifts as lines
            // run out at the end of the song either.
            for (index in 0 until afterCount) {
                nextLyricViews[index].setContextText(
                    lines.getOrNull(centre + 1 + index)
                        ?.value?.text.orEmpty(),
                )
            }
            paintedCentre = centre
            paintedTotalLines = totalLines
            paintedAskKey = askKey
        }
        // The resting row carries the karaoke sweep only while it
        // is the sung line; browsed away, it shows the line the
        // finger brought there, plain, until the window comes
        // home. Plain words are set only when they change, and
        // the sweep re-spans its standing text in place, so
        // neither asks the card for layout.
        lyricView?.let { view ->
            when {
                centre != current -> view.setPlainText(
                    centreLine.text, sungSpannable,
                )
                motionSweep -> setKaraokeText(
                    view, sungEffective, revealed, palette, isSub = false,
                    positionMs = sungAtMs, motionStyle = motionStyle,
                )
                else -> view.setPlainText(sung.text, sungSpannable)
            }
            if (view.currentTextColor != palette.onBackground) {
                view.setTextColor(palette.onBackground)
            }
        }
        applyLyricConversionPadding()
        subLyricView?.apply {
            // Reserved while a conversion mode is on, empty or not,
            // so the sung line never shifts as conversions land.
            val targetVisibility = if (
                lyricMode == AmbientLyricMode.ORIGINAL
            ) {
                View.GONE
            } else {
                View.VISIBLE
            }
            if (visibility != targetVisibility) {
                visibility = targetVisibility
            }
            when {
                sub == null -> setPlainText("", subSpannable)
                sweep -> setKaraokeText(
                    this, sub, subRevealed, palette, isSub = true,
                    positionMs = sungAtMs,
                    motionStyle = LyricMotionStyle.KaraokeSweep,
                )
                else -> setPlainText(sub.text, subSpannable)
            }
            if (currentTextColor != palette.muted) {
                setTextColor(palette.muted)
            }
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
     * posted at exact uptime instants computed from the lyric
     * clock extrapolated to now. A poll that computes the same
     * boundary, within a few milliseconds, for the same
     * eligibility leaves the armed timers standing, ambient's
     * early return; a stall, a speed change or a seek moves
     * the boundary past that tolerance and re-arms within one
     * poll instead of leaving a timer set seconds earlier to
     * fire where the line no longer is. The poll stays the
     * fallback for seeks and pauses. The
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
            // clock crosses; otherwise the poll does,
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
        val natural = eligible && preMs > 0L &&
            lastSungAskKey == askKey && lastSungIndex == current
        // The same boundary already armed, for the same
        // eligibility, with its anticipation posted or already
        // running: leave both timers standing. The clock's
        // slew moves the computed boundary a millisecond or
        // two between polls, and removing and reposting the
        // timers for that, twenty times a second, churned the
        // handler queue the boundary itself has to land in.
        // The anticipation clause matters: on the first poll
        // of a line the sung index has not been recorded yet,
        // so no anticipation was armed then, and the next poll
        // must still be free to arm it.
        if (key == lyricBoundaryKey &&
            eligible == boundaryArmedEligible &&
            abs(boundaryUptimeMs - lyricBoundaryUptimeMs) <=
            LYRIC_BOUNDARY_REARM_TOLERANCE_MS &&
            (!natural || boundaryAnticipationArmed ||
                (lyricRollPhase == LYRIC_ROLL_PRE &&
                    lyricRollKey == key))
        ) {
            return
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
        boundaryArmedEligible = eligible
        boundaryAnticipationArmed = false
        if (natural &&
            !(lyricRollPhase == LYRIC_ROLL_PRE && lyricRollKey == key)
        ) {
            val anticipationAtMs = boundaryUptimeMs - preMs
            if (anticipationAtMs <= now) {
                handler.post(lyricAnticipation)
            } else {
                handler.postAtTime(lyricAnticipation, anticipationAtMs)
            }
            boundaryAnticipationArmed = true
        }
    }

    /**
     * Arms the next word onset under a motion style on its own
     * timestamp, computed from the same extrapolated lyric clock
     * the line boundary uses, so the onset pose paints when the
     * word lands rather than at the next poll. The sweep needs no
     * timer: its quarter-character bucket is its pace, on the lock
     * screen as here. A timer already armed for the same onset
     * within the boundary tolerance is left standing, so the poll
     * does not churn the handler queue twenty times a second.
     */
    private fun scheduleMotionWordOnset(
        askKey: String?,
        line: LyricLine,
        motionStyle: LyricMotionStyle,
        sungAtMs: Long,
    ) {
        val next = if (
            motionStyle == LyricMotionStyle.KaraokeSweep ||
            !playing || !popupOpen || scrubbing
        ) {
            null
        } else {
            line.words.firstOrNull { it.startMs > sungAtMs }
        }
        if (next == null) {
            cancelMotionWordOnset()
            return
        }
        val speed = playbackSpeed()
        val now = SystemClock.uptimeMillis()
        val sungAtNow = extrapolatedSungAtMs(sungAtMs, now, speed)
        val remainingMs = ((next.startMs - sungAtNow) / speed).roundToLong()
        if (remainingMs <= 0L) {
            // At or past the onset in extrapolated time while the
            // painted line has not reached it yet: the poll paints
            // it within its interval, and no timer is armed into
            // the past.
            cancelMotionWordOnset()
            return
        }
        val key = "$askKey|${line.timeMs}|${next.startMs}|$motionStyle"
        // A millisecond past the timestamp, so the refresh reads a
        // clock that has crossed the onset rather than one a
        // rounding step short of it.
        val onsetUptimeMs = now + remainingMs + 1L
        if (key == motionOnsetKey &&
            abs(onsetUptimeMs - motionOnsetUptimeMs) <=
            LYRIC_BOUNDARY_REARM_TOLERANCE_MS
        ) {
            return
        }
        motionOnsetKey = key
        motionOnsetUptimeMs = onsetUptimeMs
        handler.removeCallbacks(motionWordOnset)
        handler.postAtTime(motionWordOnset, onsetUptimeMs)
    }

    private fun cancelMotionWordOnset() {
        handler.removeCallbacks(motionWordOnset)
        motionOnsetKey = null
        motionOnsetUptimeMs = 0L
    }

    /** The sung time extrapolated from the anchored sample to now. */
    private fun extrapolatedSungAtMs(
        sungAtMs: Long,
        nowUptimeMs: Long,
        speed: Float,
    ): Long {
        if (lyricAnchorPositionMs < 0L || lyricClockStalled ||
            lyricAnchorMediaId != song?.videoId
        ) {
            return sungAtMs
        }
        // The anchor now stands for the whole song, slewed
        // against each poll's sample, so its age is no reason
        // to distrust it: the extrapolation is the same clock
        // the words were painted from, which is what makes the
        // boundary land on the timestamp instead of near it.
        val ageMs = nowUptimeMs - lyricAnchorUptimeMs
        if (ageMs < 0L) return sungAtMs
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
        boundaryArmedEligible = null
        boundaryAnticipationArmed = false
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
                // A swap the clock made ahead of the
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
                                // The clock has not crossed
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
     * Plain words on a row, set only when they actually change.
     * Re-setting the same text asks the whole card for layout
     * again; and where the row still carries its karaoke
     * spannable, the words are set afresh even when they read
     * the same, so no sweep colour survives into a plain line.
     */
    private fun TextView.setPlainText(
        value: String,
        karaoke: SpannableString?,
    ) {
        if (text === karaoke || text?.toString() != value) {
            text = value
        }
    }

    /**
     * A line mid-sweep: sung characters in full white, the rest
     * held back, the character being sung between the two, so
     * the light travels through the line instead of jumping
     * word to word. The line's spannable stands for the whole
     * line and only its colour spans move, re-applied in place
     * with the row's own invalidate: colour moves no glyph, so
     * the standing layout is already right and no bucket
     * repaint relayouts the card or redraws the blurred rows
     * around it. A new line, or a row whose text was replaced
     * under the cache, builds its spannable once and sets it.
     */
    private fun setKaraokeText(
        view: TextView,
        line: LyricLine,
        revealed: Float,
        palette: FloatingPalette,
        isSub: Boolean,
        positionMs: Long,
        motionStyle: LyricMotionStyle,
    ) {
        val cached = if (isSub) subSpannable else sungSpannable
        val cachedText = if (isSub) subSpannableText else sungSpannableText
        val styleStands = isSub || sungSpannableStyle == motionStyle
        if (cached != null && cachedText == line.text && styleStands &&
            view.text === cached
        ) {
            cached.getSpans(0, cached.length, Any::class.java)
                .forEach { cached.removeSpan(it) }
            applyMotionSpans(
                cached, line, revealed, palette,
                motionStyle, positionMs, view.textSize,
            )
            view.invalidate()
            return
        }
        val spannable = SpannableString(line.text)
        applyMotionSpans(
            spannable, line, revealed, palette,
            motionStyle, positionMs, view.textSize,
        )
        if (isSub) {
            subSpannable = spannable
            subSpannableText = line.text
        } else {
            sungSpannable = spannable
            sungSpannableText = line.text
            sungSpannableStyle = motionStyle
        }
        view.text = spannable
    }

    /**
     * The shared motion style as spans on the sung row, sampled from
     * the same timestamp arithmetic the player and the video painter
     * read, so the popup stages the word the song is on and a seek
     * lands on the same pose everywhere. Spans are all a TextView row
     * can carry: travel becomes a baseline shift, scale a relative
     * size held small enough not to reflow the card, flip a size and
     * alpha dip, rotate a baseline slope across the word, particles a
     * coloured spark shadow on the sung word. The conversion row
     * always sweeps plain, so the two lines never compete.
     */
    private fun applyMotionSpans(
        spannable: Spannable,
        line: LyricLine,
        revealed: Float,
        palette: FloatingPalette,
        style: LyricMotionStyle,
        positionMs: Long,
        textSizePx: Float,
    ) {
        val textLength = line.text.length
        if (textLength == 0) return
        fun span(what: Any, start: Int, end: Int) {
            val from = start.coerceIn(0, textLength)
            val to = end.coerceIn(from, textLength)
            if (to > from) spannable.setSpan(what, from, to, SpannedFlag)
        }
        // Rounded up, as in the player: a typed character appears
        // when its slot begins, so the glyph in progress is already
        // shown and the caret stands after it, where flooring typed
        // every character a slot behind the voice.
        val typed = ceil(revealed.coerceIn(0f, textLength.toFloat())).toInt()
        when (style) {
            LyricMotionStyle.Typewriter, LyricMotionStyle.CodeEditor -> {
                if (style == LyricMotionStyle.CodeEditor) {
                    span(TypefaceSpan("monospace"), 0, textLength)
                    for (token in rustTokens(line.text)) {
                        val colour = rustTokenColor(token.kind)
                        span(
                            ForegroundColorSpan(colour),
                            token.start, minOf(token.end, typed),
                        )
                        span(
                            ForegroundColorSpan(
                                ColorUtils.setAlphaComponent(colour, 0)
                            ),
                            maxOf(token.start, typed), token.end,
                        )
                    }
                    // Words the tokenizer left plain still type in.
                    span(
                        ForegroundColorSpan(
                            ColorUtils.setAlphaComponent(palette.onBackground, 0)
                        ),
                        typed, textLength,
                    )
                } else {
                    span(ForegroundColorSpan(palette.onBackground), 0, typed)
                    span(
                        ForegroundColorSpan(
                            ColorUtils.setAlphaComponent(palette.onBackground, 0)
                        ),
                        typed, textLength,
                    )
                }
                // The caret stands on the next character's cell, blinking
                // on the song's clock, and rests after the last one.
                if (positionMs < line.endMs + 600L &&
                    (positionMs / 530L) % 2L == 0L
                ) {
                    val caret = typed.coerceAtMost(textLength - 1)
                    span(
                        BackgroundColorSpan(0xFF8FE3C0.toInt()),
                        caret, caret + 1,
                    )
                    if (typed < textLength) {
                        span(
                            ForegroundColorSpan(0xFF0D1117.toInt()),
                            caret, caret + 1,
                        )
                    }
                }
                return
            }
            LyricMotionStyle.WordColor -> {
                var char = 0
                for ((index, word) in line.words.withIndex()) {
                    val start = line.text.indexOf(word.text, char)
                        .takeIf { it >= 0 } ?: char
                    val end = start + word.text.length
                    val sungWord = positionMs >= word.startMs
                    span(
                        ForegroundColorSpan(
                            ColorUtils.setAlphaComponent(
                                lyricMotionWordColor(index),
                                if (sungWord) 255 else 120,
                            )
                        ),
                        start, end,
                    )
                    char = end
                }
                return
            }
            else -> applyKaraokeSpans(spannable, textLength, revealed, palette)
        }
        if (style == LyricMotionStyle.KaraokeSweep) return
        var char = 0
        for ((index, word) in line.words.withIndex()) {
            val start = line.text.indexOf(word.text, char)
                .takeIf { it >= 0 } ?: char
            val end = (start + word.text.length).coerceAtMost(textLength)
            char = end
            if (end <= start) continue
            val sample = sampleLyricMotion(
                style, index, word.startMs, word.endMs,
                line.timeMs, line.endMs, positionMs.toFloat(),
                wordCharCount = word.text.length,
            )
            val singing = positionMs in word.startMs until word.endMs
            when (style) {
                LyricMotionStyle.Blur -> {
                    if (sample.blurEm > 0.01f) {
                        span(
                            MaskFilterSpan(
                                BlurMaskFilter(
                                    (sample.blurEm * textSizePx)
                                        .coerceIn(1f, textSizePx * 0.35f),
                                    BlurMaskFilter.Blur.NORMAL,
                                )
                            ),
                            start, end,
                        )
                    }
                }
                LyricMotionStyle.Zoom, LyricMotionStyle.WordScale,
                LyricMotionStyle.Flip -> {
                    val size = abs(sample.scaleY).coerceIn(0.55f, 1.16f)
                    if (abs(size - 1f) > 0.01f) {
                        span(RelativeSizeSpan(size), start, end)
                    }
                    if (sample.alpha < 0.98f) {
                        span(
                            ForegroundColorSpan(
                                ColorUtils.setAlphaComponent(
                                    palette.onBackground,
                                    (sample.alpha * 255).roundToInt(),
                                )
                            ),
                            start, end,
                        )
                    }
                    val shift = (sample.dyEm * textSizePx).roundToInt()
                    if (shift != 0) span(BaselineShiftSpan(shift), start, end)
                }
                LyricMotionStyle.SplitLetters, LyricMotionStyle.Wave -> {
                    if (singing || style == LyricMotionStyle.Wave) {
                        for (offset in 0 until word.text.length) {
                            val charSample = sampleLyricMotionChar(
                                style, index, offset, word.text.length,
                                word.startMs, word.endMs,
                                positionMs.toFloat(),
                            )
                            val shift = (charSample.dyEm * textSizePx)
                                .roundToInt()
                            if (shift != 0) {
                                span(
                                    BaselineShiftSpan(shift),
                                    start + offset, start + offset + 1,
                                )
                            }
                        }
                    }
                }
                LyricMotionStyle.Rotate -> {
                    val slope = sample.rotationDeg / 10f
                    for (offset in 0 until word.text.length) {
                        val centred = offset - (word.text.length - 1) / 2f
                        val shift = (centred * slope * textSizePx * 0.08f)
                            .roundToInt()
                        if (shift != 0) {
                            span(
                                BaselineShiftSpan(shift),
                                start + offset, start + offset + 1,
                            )
                        }
                    }
                }
                LyricMotionStyle.Glitch -> {
                    val shift = (sample.dyEm * textSizePx).roundToInt()
                    if (shift != 0) span(BaselineShiftSpan(shift), start, end)
                    if (sample.glitch > 0.02f) {
                        span(
                            ShadowSpan(
                                textSizePx * 0.10f * sample.glitch,
                                0xFFFF3B5C.toInt(),
                            ),
                            start, end,
                        )
                    }
                }
                LyricMotionStyle.Particles -> {
                    if (singing) {
                        span(
                            ShadowSpan(
                                textSizePx * 0.16f,
                                lyricMotionWordColor(index),
                            ),
                            start, end,
                        )
                    }
                    val shift = (sample.dyEm * textSizePx).roundToInt()
                    if (shift != 0) span(BaselineShiftSpan(shift), start, end)
                }
                LyricMotionStyle.Underline -> {
                    if (singing && sample.underline > 0f) {
                        val upto = start + (word.text.length *
                            sample.underline).roundToInt()
                        span(UnderlineSpan(), start, upto.coerceAtLeast(start + 1))
                    }
                }
                else -> {
                    // Rise, bounce, float and beat shake travel on the
                    // baseline; their colour is the sweep's own.
                    val shift = (sample.dyEm * textSizePx).roundToInt()
                    if (shift != 0) span(BaselineShiftSpan(shift), start, end)
                    if (sample.alpha < 0.98f) {
                        span(
                            ForegroundColorSpan(
                                ColorUtils.setAlphaComponent(
                                    palette.onBackground,
                                    (sample.alpha * 255).roundToInt(),
                                )
                            ),
                            start, end,
                        )
                    }
                }
            }
        }
    }

    /** A word lifted or dropped by [shiftPx] without moving its cell. */
    private class BaselineShiftSpan(
        private val shiftPx: Int,
    ) : CharacterStyle() {
        override fun updateDrawState(paint: TextPaint) {
            paint.baselineShift += shiftPx
        }
    }

    /** A coloured spark shadow standing in for free particles. */
    private class ShadowSpan(
        private val radius: Float,
        private val colour: Int,
    ) : CharacterStyle() {
        override fun updateDrawState(paint: TextPaint) {
            paint.setShadowLayer(radius, 0f, 0f, colour)
        }
    }

    /** The sweep's three spans, ambient's shape in this card's ink. */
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
        // Ambient's karaoke pace, KARAOKE_TICK_MS on the lock
        // screen: the poll that checks the playhead against
        // the lyric clock and, when the quarter-character
        // bucket has moved, repaints the sweep. Nothing sweeps
        // between polls.
        private const val KARAOKE_POLL_MS = 50L
        // The lyric clock's correction bounds: a sample this
        // far from the clock is a seek or a stall and
        // re-anchors it outright, while a standing offset
        // beyond the slew floor is eased away a quarter per
        // poll. The slew's largest step stays under one poll's
        // advance, so the words never run backwards.
        private const val LYRIC_CLOCK_DRIFT_MS = 150L
        private const val LYRIC_CLOCK_SLEW_MIN_MS = 24L
        // A playhead sample unmoved this long while the song
        // claims to play is a stall, not chunkiness: two polls
        // and a margin, short enough that the clock freezes
        // near where the song did.
        private const val LYRIC_CLOCK_STALL_MS = 120L
        // How far the computed boundary may move between polls
        // before the armed timers are worth reposting, the
        // lock screen's own boundary lead.
        private const val LYRIC_BOUNDARY_REARM_TOLERANCE_MS = 8L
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
        private const val MOTION_DROPDOWN_TAG = "floating-motion-dropdown"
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
