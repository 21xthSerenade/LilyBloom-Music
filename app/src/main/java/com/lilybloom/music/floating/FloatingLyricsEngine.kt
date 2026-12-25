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
import android.view.Gravity
import android.view.MotionEvent
import android.view.View
import android.view.ViewConfiguration
import android.view.ViewGroup
import android.view.WindowManager
import android.view.animation.DecelerateInterpolator
import android.view.animation.LinearInterpolator
import android.view.animation.PathInterpolator
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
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
import android.content.Intent
import com.lilybloom.music.MainActivity
import com.lilybloom.music.R
import com.lilybloom.music.data.lyrics.LYRIC_LINE_LEAD_BEYOND_WORD_MS
import com.lilybloom.music.data.lyrics.lyricLineActivationMs
import com.lilybloom.music.data.lyrics.lyricWordPositionMs
import com.lilybloom.music.data.lyrics.lyricSweepPositionMs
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

/** LilyBloom's floating lyrics: a round bubble wearing the listener's chosen app icon. */
internal class FloatingLyricsEngine(appContext: Context) {

    internal val context: Context = AppLocale.wrap(appContext.applicationContext)
    internal val windowManager: WindowManager =
        context.getSystemService(WindowManager::class.java)
    internal val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    internal val handler = Handler(Looper.getMainLooper())

    internal var controller: MediaController? = null
    internal var controllerFuture:
        com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    internal var bubbleRoot: FrameLayout? = null
    internal var bubbleParams: WindowManager.LayoutParams? = null
    internal var bubbleAdded = false
    internal var bubbleIcon: ImageView? = null

    internal var popupRoot: FrameLayout? = null
    internal var popupParams: WindowManager.LayoutParams? = null
    internal var popupAdded = false
    internal var popupOpen = false
    internal var popupClosing = false
    internal var popupTransition = 0
    internal var popupResizing = false
    internal var popupStyleDirty = false
    internal var popupAnimator: ValueAnimator? = null

    internal var dismissRoot: FrameLayout? = null
    internal var dismissParams: WindowManager.LayoutParams? = null
    internal var dismissAdded = false
    internal var dismissHot = false

    internal var backgroundArt: ImageView? = null
    internal var coverView: ImageView? = null
    internal var titleView: TextView? = null
    internal var artistView: TextView? = null
    internal var previousButton: ImageButton? = null
    internal var playPauseButton: ImageButton? = null
    internal var nextButton: ImageButton? = null
    internal var seekView: FloatingSeekView? = null
    internal var elapsedView: TextView? = null
    internal var remainingView: TextView? = null
    internal var lyricContainer: LinearLayout? = null
    internal var lyricView: TextView? = null
    internal var subLyricView: TextView? = null
    internal val previousLyricViews = mutableListOf<TextView>()
    internal val nextLyricViews = mutableListOf<TextView>()
    internal var closeButton: ImageButton? = null
    internal var translateButton: ImageButton? = null
    internal var romanizeButton: ImageButton? = null
    internal var settingsButton: ImageButton? = null
    internal var playerPanel: LinearLayout? = null
    internal var popupContent: LinearLayout? = null
    internal var resizeHandle: FloatingResizeHandleView? = null

    internal var song: Song? = null
    internal var playing = false
    internal var durationMs = 0L
    internal var scrubbing = false
    internal var scrubFraction = 0f
    internal var artworkBitmap: Bitmap? = null
    /** The precomputed blurred cover, and what it was made from. */
    internal var blurredArtwork: Bitmap? = null
    internal var blurredArtworkFor: Bitmap? = null
    internal var blurredArtworkPercent: Int = Int.MIN_VALUE
    internal var artworkForMediaId: String? = null
    internal var artworkDominant = Color.BLACK
    internal var lyricMode: AmbientLyricMode = AmbientLyricMode.ORIGINAL
    internal var modeLoading = false
    internal var lyricRenderKey = ""
    internal var lyricButtonsKey = ""
    internal var lastLyricLineCount = 3
    internal var lyricScrollOffsetLines = 0f
    internal var lyricTouchDown = false
    internal var lyricScrollAnimator: ValueAnimator? = null
    internal val lyricScrollReturn = Runnable { animateLyricScrollHome() }
    internal var lastSungAskKey: String? = null
    internal var lastSungIndex = -1
    internal var lyricBoundaryKey: String? = null
    internal var lyricBoundaryAskKey: String? = null
    internal var lyricBoundaryNextIndex = -1
    internal var lyricBoundaryUptimeMs = 0L
    internal val lyricBoundary = Runnable {
        lyricBoundaryKey = null
        boundaryArmedEligible = null
        refresh()
    }
    internal var lyricLineAnimator: ValueAnimator? = null
    internal var motionOnsetKey: String? = null
    internal var motionOnsetUptimeMs = 0L
    internal val motionWordOnset = Runnable {
        motionOnsetKey = null
        refresh()
    }
    internal var lyricAnchorPositionMs = -1L
    internal var lyricAnchorUptimeMs = 0L
    internal var lyricAnchorMediaId: String? = null
    internal var lyricAnchorSpeed = 1f
    internal var lastClockSampleMs = -1L
    internal var lastClockSampleAtMs = 0L
    internal var lyricClockStalled = false
    internal var playPauseKey: String? = null

    internal var filteredLinesAskKey: String? = null
    internal var filteredLinesSource: List<LyricLine>? = null
    internal var filteredLines: List<IndexedValue<LyricLine>> = emptyList()
    internal var filteredLinesSorted = true
    internal var filteredLinesTimed = false

    internal var paintedCentre = Int.MIN_VALUE
    internal var paintedTotalLines = -1
    internal var paintedAskKey: String? = null
    internal var laidOutTotalLines = -1
    internal var laidOutCounts: Pair<Int, Int> = 0 to 0

    internal var sungSpannable: SpannableString? = null
    internal var sungSpannableText: String? = null
    internal var sungSpannableStyle: LyricMotionStyle? = null
    internal var subSpannable: SpannableString? = null
    internal var subSpannableText: String? = null

    internal var boundaryArmedEligible: Boolean? = null

    private var pollScheduledAtMs = 0L

    internal var lastFetchCheckKey: String? = null

    internal val linesByAsk = boundedCache<List<LyricLine>>()
    internal val translatedByAsk = boundedCache<List<LyricLine>>()
    internal val romanizedByAsk = boundedCache<List<LyricLine>>()
    internal val lyricsInFlight = mutableSetOf<String>()
    internal val lyricsMissedUnder = mutableMapOf<String, Long>()
    internal val modeAttempted = mutableSetOf<String>()
    internal var lyricsJob: Job? = null
    internal var modeJob: Job? = null
    internal var artworkJob: Job? = null

    internal var snapAnimator: ValueAnimator? = null
    internal var destroyed = false

    private val poll = object : Runnable {
        override fun run() {
            refresh()
            val interval = when {
                popupOpen && playing -> KARAOKE_POLL_MS
                popupOpen -> POPUP_POLL_MS
                else -> IDLE_POLL_MS
            }
            val now = SystemClock.uptimeMillis()
            var nextAtMs = pollScheduledAtMs + interval
            if (nextAtMs <= now) nextAtMs = now + interval
            pollScheduledAtMs = nextAtMs
            handler.postAtTime(this, nextAtMs)
        }
    }

    internal val playerListener = object : Player.Listener {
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
        scope.launch {
            AppSettings.lyricMotionStyle.collect { onMotionStyleChanged() }
        }
        scope.launch { ImportedFonts.selectedChoice.collect { applyFonts() } }
        scope.launch {
            AppSettings.translationLanguage.collect {
                translatedByAsk.clear()
                modeAttempted.removeAll { it.startsWith("TRANSLATED|") }
                ensureModeLines()
            }
        }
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

    /** Sets a context row's words only when they change. */
    internal fun TextView.setContextText(value: String) {
        if (text?.toString() != value) text = value
    }

    internal data class FloatingPalette(
        val background: Int,
        val onBackground: Int,
        val muted: Int,
    )

    /** What one lyrics lookup for [videoId] is made under. */
    internal fun lyricsAskKey(videoId: String): String {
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
    internal fun currentAskKey(): String? = song?.videoId?.let(::lyricsAskKey)

    internal fun View.resetSlotTransform() {
        translationY = 0f
        scaleX = 1f
        scaleY = 1f
        alpha = if (Build.VERSION.SDK_INT < Build.VERSION_CODES.S &&
            (this in previousLyricViews || this in nextLyricViews)
        ) {
            0.55f
        } else {
            1f
        }
    }

    /** Plain words on a row, set only when they actually change. */
    internal fun TextView.setPlainText(
        value: String,
        karaoke: SpannableString?,
    ) {
        if (text === karaoke || text?.toString() != value) {
            text = value
        }
    }

    /** A word lifted or dropped by [shiftPx] without moving its cell. */
    internal class BaselineShiftSpan(
        private val shiftPx: Int,
    ) : CharacterStyle() {
        override fun updateDrawState(paint: TextPaint) {
            paint.baselineShift += shiftPx
        }
    }

    /** A coloured spark shadow standing in for free particles. */
    internal class ShadowSpan(
        private val radius: Float,
        private val colour: Int,
    ) : CharacterStyle() {
        override fun updateDrawState(paint: TextPaint) {
            paint.setShadowLayer(radius, 0f, 0f, colour)
        }
    }

    internal fun String.differsFrom(original: String): Boolean =
        trim().lowercase(Locale.ROOT) != original.trim().lowercase(Locale.ROOT)

    private fun <T> boundedCache(): LinkedHashMap<String, T> =
        object : LinkedHashMap<String, T>(8, 0.75f, true) {
            override fun removeEldestEntry(
                eldest: MutableMap.MutableEntry<String, T>,
            ): Boolean = size > MAX_CACHED_TRACKS
        }

    companion object {
        internal const val BUBBLE_SIZE_DP = 56f
        internal const val DISMISS_SIZE_DP = 72f
        private const val WIDE_WIDTH_DP = 400
        internal const val ARTWORK_PX = 384
        private const val MAX_CACHED_TRACKS = 8
        internal const val LONG_PRESS_MS = 450L
        internal const val TAP_MAX_MS = 400L
        internal const val KARAOKE_POLL_MS = 50L
        internal const val LYRIC_CLOCK_DRIFT_MS = 150L
        internal const val LYRIC_CLOCK_SLEW_MIN_MS = 24L
        internal const val LYRIC_CLOCK_STALL_MS = 120L
        internal const val LYRIC_BOUNDARY_REARM_TOLERANCE_MS = 8L
        internal const val LYRIC_LINE_CHANGE_MS = 400L
        internal const val LYRIC_LINE_CHANGE_MIN_MS = 240L
        internal const val LYRIC_FAN_STEP_MS = 16L
        internal const val LYRIC_SCROLL_IDLE_MS = 2_500L
        private const val POPUP_POLL_MS = 250L
        private const val IDLE_POLL_MS = 600L
        internal const val WRAP = WindowManager.LayoutParams.WRAP_CONTENT
        internal const val SpannedFlag = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
    }
}
