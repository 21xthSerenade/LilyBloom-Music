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

    private val context: Context = AppLocale.wrap(appContext.applicationContext)
    private val windowManager: WindowManager =
        context.getSystemService(WindowManager::class.java)
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main.immediate)
    private val handler = Handler(Looper.getMainLooper())

    private var controller: MediaController? = null
    private var controllerFuture:
        com.google.common.util.concurrent.ListenableFuture<MediaController>? = null

    private var bubbleRoot: FrameLayout? = null
    private var bubbleParams: WindowManager.LayoutParams? = null
    private var bubbleAdded = false
    private var bubbleIcon: ImageView? = null

    private var popupRoot: FrameLayout? = null
    private var popupParams: WindowManager.LayoutParams? = null
    private var popupAdded = false
    private var popupOpen = false
    private var popupClosing = false
    private var popupTransition = 0
    private var popupResizing = false
    private var popupStyleDirty = false
    private var popupAnimator: ValueAnimator? = null

    private var dismissRoot: FrameLayout? = null
    private var dismissParams: WindowManager.LayoutParams? = null
    private var dismissAdded = false
    private var dismissHot = false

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
    private val previousLyricViews = mutableListOf<TextView>()
    private val nextLyricViews = mutableListOf<TextView>()
    private var closeButton: ImageButton? = null
    private var translateButton: ImageButton? = null
    private var romanizeButton: ImageButton? = null
    private var settingsButton: ImageButton? = null
    private var playerPanel: LinearLayout? = null
    private var popupContent: LinearLayout? = null
    private var resizeHandle: FloatingResizeHandleView? = null

    private var song: Song? = null
    private var playing = false
    private var durationMs = 0L
    private var scrubbing = false
    private var scrubFraction = 0f
    private var artworkBitmap: Bitmap? = null
    /** The precomputed blurred cover, and what it was made from. */
    private var blurredArtwork: Bitmap? = null
    private var blurredArtworkFor: Bitmap? = null
    private var blurredArtworkPercent: Int = Int.MIN_VALUE
    private var artworkForMediaId: String? = null
    private var artworkDominant = Color.BLACK
    private var lyricMode: AmbientLyricMode = AmbientLyricMode.ORIGINAL
    private var modeLoading = false
    private var lyricRenderKey = ""
    private var lyricButtonsKey = ""
    private var lastLyricLineCount = 3
    private var lyricScrollOffsetLines = 0f
    private var lyricTouchDown = false
    private var lyricScrollAnimator: ValueAnimator? = null
    private val lyricScrollReturn = Runnable { animateLyricScrollHome() }
    private var lastSungAskKey: String? = null
    private var lastSungIndex = -1
    private var lyricBoundaryKey: String? = null
    private var lyricBoundaryAskKey: String? = null
    private var lyricBoundaryNextIndex = -1
    private var lyricBoundaryUptimeMs = 0L
    private val lyricBoundary = Runnable {
        lyricBoundaryKey = null
        boundaryArmedEligible = null
        refresh()
    }
    private var lyricLineAnimator: ValueAnimator? = null
    private var motionOnsetKey: String? = null
    private var motionOnsetUptimeMs = 0L
    private val motionWordOnset = Runnable {
        motionOnsetKey = null
        refresh()
    }
    private var lyricAnchorPositionMs = -1L
    private var lyricAnchorUptimeMs = 0L
    private var lyricAnchorMediaId: String? = null
    private var lyricAnchorSpeed = 1f
    private var lastClockSampleMs = -1L
    private var lastClockSampleAtMs = 0L
    private var lyricClockStalled = false
    private var playPauseKey: String? = null

    private var filteredLinesAskKey: String? = null
    private var filteredLinesSource: List<LyricLine>? = null
    private var filteredLines: List<IndexedValue<LyricLine>> = emptyList()
    private var filteredLinesSorted = true
    private var filteredLinesTimed = false

    private var paintedCentre = Int.MIN_VALUE
    private var paintedTotalLines = -1
    private var paintedAskKey: String? = null
    private var laidOutTotalLines = -1
    private var laidOutCounts: Pair<Int, Int> = 0 to 0

    private var sungSpannable: SpannableString? = null
    private var sungSpannableText: String? = null
    private var sungSpannableStyle: LyricMotionStyle? = null
    private var subSpannable: SpannableString? = null
    private var subSpannableText: String? = null

    private var boundaryArmedEligible: Boolean? = null

    private var pollScheduledAtMs = 0L

    private var lastFetchCheckKey: String? = null

    private val linesByAsk = boundedCache<List<LyricLine>>()
    private val translatedByAsk = boundedCache<List<LyricLine>>()
    private val romanizedByAsk = boundedCache<List<LyricLine>>()
    private val lyricsInFlight = mutableSetOf<String>()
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

    private fun overlayParams(width: Int, height: Int): WindowManager.LayoutParams =
        WindowManager.LayoutParams(
            width,
            height,
            WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY,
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

    private fun buildBubble() {
        val size = dp(BUBBLE_SIZE_DP)
        val icon = ImageView(context).apply {
            scaleType = ImageView.ScaleType.CENTER_CROP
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
                        if (!popupAdded) showDismissTarget()
                    }
                    if (dragging && popupAdded) {
                        val popup = popupParams
                        if (popup != null) {
                            popup.x = (startPopupX + dx).roundToInt()
                            popup.y = (startPopupY + dy).roundToInt()
                            clampPopupOnScreen(popup)
                            updateWindow(popupRoot, popup, popupAdded)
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

    /** The player half of the popup, in the order the listener laid out. */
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

        val lyrics = LinearLayout(context).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_VERTICAL
            isVerticalScrollBarEnabled = false
            isHorizontalScrollBarEnabled = false
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10f) }
        }
        lyricContainer = lyrics
        lyricView = lyricText(palette, 24f, muted = false).apply {
            setPadding(dp(8f), 0, dp(8f), 0)
            setAutoSizeTextTypeUniformWithConfiguration(
                15, 24, 1, android.util.TypedValue.COMPLEX_UNIT_SP,
            )
            setLineSpacing(0f, 1.18f)
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(activeRowHeightDp()),
            )
        }
        subLyricView = lyricText(palette, 13f, muted = true, maxLines = 1).apply {
            visibility = View.GONE
            setPadding(dp(8f), 0, dp(8f), 0)
            setAutoSizeTextTypeUniformWithConfiguration(
                10, 13, 1, android.util.TypedValue.COMPLEX_UNIT_SP,
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(subRowHeightDp()),
            ).apply {
                topMargin = dp(subGapDp())
                bottomMargin = dp(subGapDp())
            }
        }
        lyrics.addView(lyricView)
        lyrics.addView(subLyricView)
        panel.addView(lyrics)
        previousLyricViews.clear()
        nextLyricViews.clear()
        laidOutTotalLines = -1
        paintedCentre = Int.MIN_VALUE
        layoutLyricRows(3)
        attachLyricScroll(lyrics)

        val corner = LinearLayout(context).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply {
                topMargin = dp(8f)
                marginEnd = dp(44f)
            }
        }
        closeButton = iconButton(
            R.drawable.ic_island_close, palette, 40f,
            R.string.floating_close_popup,
        ) {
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
        ) { openFloatingSettings() }
        corner.addView(translateButton)
        corner.addView(romanizeButton)
        corner.addView(settingsButton)
        panel.addView(corner)
        return panel
    }

    /** Scrolling the lyric window by hand: a vertical drag shifts the window line by line away. */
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

    /** One blurred context row, before or after the sung line. */
    private fun contextLyricText(palette: FloatingPalette): TextView =
        lyricText(palette, 18f, muted = true, maxLines = 1).apply {
            setAutoSizeTextTypeUniformWithConfiguration(
                12, 18, 1, android.util.TypedValue.COMPLEX_UNIT_SP,
            )
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(lyricRowHeightDp()),
            )
            setPadding(dp(8f), 0, dp(8f), 0)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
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

    /** Grows the context pools to hold [before] rows above the sung line and [after] below it. */
    private fun ensureLyricPools(before: Int, after: Int) {
        val container = lyricContainer ?: return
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

    /** Splits [totalLines] around the sung line with four more rows after it than before it. */
    private fun layoutLyricRows(totalLines: Int): Pair<Int, Int> {
        if (totalLines == laidOutTotalLines) return laidOutCounts
        val context = (totalLines - 1).coerceAtLeast(0)
        val before = when {
            context <= 2 -> context / 2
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

    /** Sets a context row's words only when they change. */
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

    /** Sizes the popup window from the saved style and switches the inside between wrapping. */
    private fun applyPopupSize(style: FloatingStyle): Boolean {
        val params = popupParams ?: return false
        val maxWidthPx = (screenWidthPx() - dp(38f)).coerceAtLeast(dp(200f))
        val widthPx = dp(style.widthDp.toFloat()).coerceAtMost(maxWidthPx)
        val heightPx = if (style.heightDp > 0) {
            dp(style.heightDp.toFloat())
                .coerceAtMost((screenHeightPx() - dp(38f)).coerceAtLeast(dp(200f)))
        } else {
            WRAP
        }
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

    /** Explicit height: content and panel fill the window and the lyric column absorbs the. */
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
        for (panel in listOf(playerPanel)) {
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
    }

    /** Dragging the corner handle resizes the card. */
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
                            applyPopupLayoutMode(explicitHeight = true)
                        }
                        moved = true
                        params.x = x
                        params.y = y
                        params.width = width
                        params.height = height
                        updateWindow(root, params, popupAdded)
                        placeBubbleAtPopupCorner()
                        refreshLyricsForSize()
                    }
                    true
                }
                MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> {
                    val wasResizing = popupResizing
                    popupResizing = false
                    handle.dragging = false
                    if (wasResizing && moved) {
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

    /** Keeps the card where its corner bubble stays whole on screen. */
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

    /** Stops the transition animator without letting its end listener act. */
    private fun cancelPopupAnimator() {
        popupAnimator?.apply {
            removeAllUpdateListeners()
            removeAllListeners()
            cancel()
        }
        popupAnimator = null
    }

    /** The one smooth motion, opening or folding. */
    private fun animatePopupTransition(opening: Boolean, generation: Int) {
        val root = popupRoot ?: return
        val bubble = bubbleParams
        val popup = popupParams
        val startAlpha = root.alpha
        val targetAlpha = if (opening) 1f else 0f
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
        root.setLayerType(View.LAYER_TYPE_HARDWARE, null)
        val baseDurationMs = 240L
        val distance = abs(targetAlpha - startAlpha).coerceIn(0f, 1f)
        cancelPopupAnimator()
        popupAnimator = ValueAnimator.ofFloat(0f, 1f).apply {
            duration = (baseDurationMs * distance).roundToInt()
                .toLong().coerceIn(100L, baseDurationMs)
            interpolator = LinearInterpolator()
            addUpdateListener { animator ->
                if (generation != popupTransition) return@addUpdateListener
                val fraction = animator.animatedValue as Float
                root.alpha = startAlpha + (targetAlpha - startAlpha) * fraction
                if (bubble != null && popup != null && bubbleAdded &&
                    (offsetX != 0 || offsetY != 0)
                ) {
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
                    if (opening) {
                        root.setLayerType(View.LAYER_TYPE_NONE, null)
                    }
                    if (!opening) {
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

    /** Overlay windows stack in the order they were added, and the bubble was added first. */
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
        cancelPopupAnimator()
        val style = FloatingLyricsPreferences.style.value
        if (reopening) {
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
            cancelLyricLineTransition()
            playerPanel?.visibility = View.VISIBLE
            applyPopupSize(style)
            placeByCentre(params, style.popupXFraction, style.popupYFraction)
            clampPopupOnScreen(params)
            popupStyleDirty = false
            artworkBitmap?.let { coverView?.setImageBitmap(it) }
            applyPopupBackground()
            applyFonts()
            applyTouchThrough()
            root.alpha = 0f
            root.scaleX = 1f
            root.scaleY = 1f
            popupAdded = addWindow(root, params)
            if (popupAdded) raiseBubbleAbovePopup()
        }
        popupOpen = popupAdded
        if (!popupOpen) return
        bubbleIcon?.setImageResource(AppIcon.current(context).iconRes)
        animatePopupTransition(opening = true, generation = generation)
        if (!reopening) lyricRenderKey = ""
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
        removeWindow(popupRoot, popupAdded, immediate = true)
        popupAdded = false
        popupRoot?.setLayerType(View.LAYER_TYPE_NONE, null)
    }

    /** The gear: Floating lyrics settings live in the app's Settings page alone. */
    private fun openFloatingSettings() {
        FloatingSettingsRequest.request()
        closePopup()
        runCatching {
            context.startActivity(
                Intent(context, MainActivity::class.java)
                    .addFlags(
                        Intent.FLAG_ACTIVITY_NEW_TASK or
                            Intent.FLAG_ACTIVITY_SINGLE_TOP,
                    )
                    .putExtra(FloatingSettingsRequest.EXTRA_OPEN_SETTINGS, true),
            )
        }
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
        if (target == params.flags) return
        params.flags = target
        updateWindow(popupRoot, params, popupAdded)
    }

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

    /** The popup's resolved colours, neutral like the rest of the app's chrome. */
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

    /** The shared motion style changed, wherever it was picked: the floating settings. */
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
        if (popupClosing) {
            popupStyleDirty = true
            return
        }
        bubbleIcon?.setImageResource(AppIcon.current(context).iconRes)
        val params = popupParams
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

    /** The cover shrunk until its detail is gone, cached per cover. */
    private fun blurredArtwork(blurPercent: Int): Bitmap? {
        val source = artworkBitmap ?: return null
        if (blurredArtworkFor === source &&
            blurredArtworkPercent == blurPercent
        ) {
            blurredArtwork?.let { return it }
        }
        val divisor = (6f + blurPercent / 100f * 30f).toInt().coerceIn(4, 40)
        val width = (source.width / divisor).coerceAtLeast(8)
        val height = (source.height / divisor).coerceAtLeast(8)
        val softened = runCatching {
            Bitmap.createScaledBitmap(source, width, height, true)
        }.getOrDefault(source)
        blurredArtwork = softened
        blurredArtworkFor = source
        blurredArtworkPercent = blurPercent
        return softened
    }

    private fun applyPopupBackground() {
        if (popupClosing) {
            popupStyleDirty = true
            return
        }
        val root = popupRoot ?: return
        val style = FloatingLyricsPreferences.style.value
        val palette = palette(style)
        val glass = AppSettings.liquidGlass.value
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
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                setRenderEffect(null)
            }
            if (blurred) {
                setImageBitmap(blurredArtwork(style.blurPercent))
                alpha = opacity
            }
        }
        root.background = GradientDrawable(
            GradientDrawable.Orientation.TOP_BOTTOM,
            if (blurred) {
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
            closeButton, settingsButton,
        )) {
            button?.setColorFilter(palette.onBackground)
        }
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
        if (popupClosing) return
        val player = controller
        val item = player?.currentMediaItem
        val currentSong = item?.toSong()
        val mediaId = item?.mediaId
        playing = player?.playWhenReady == true &&
            player.playbackState != Player.STATE_ENDED &&
            player.playbackState != Player.STATE_IDLE
        durationMs = player?.duration?.takeIf { it > 0L }
            ?: currentSong?.durationMillis()?.takeIf { it > 0L }
            ?: 0L
        val trackChanged = mediaId != song?.videoId
        if (trackChanged) {
            song = currentSong
            lyricRenderKey = ""
            if (mediaId != artworkForMediaId) {
                loadArtworkIfNeeded(currentSong)
            }
        }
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

    /** The playhead the player's own lyrics read. */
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

    /** Where the song is on the lyric clock: the anchored sample extrapolated by the wall at. */
    private fun lyricClockPositionMs(sampleMs: Long, mediaId: String?): Long {
        val now = SystemClock.uptimeMillis()
        val speed = playbackSpeed()
        if (sampleMs != lastClockSampleMs) {
            lastClockSampleMs = sampleMs
            lastClockSampleAtMs = now
            if (lyricClockStalled &&
                mediaId != null && mediaId == lyricAnchorMediaId
            ) {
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

    /** What one lyrics lookup for [videoId] is made under. */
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

    /** The ask's sung lines, blank gaps dropped and each line's original index kept for the. */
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

    /** The last line whose timestamp the song has reached. */
    private fun currentLineIndex(
        lines: List<IndexedValue<LyricLine>>,
        sungAtMs: Long,
    ): Int {
        fun activation(index: Int): Long = lyricLineActivationMs(
            lines.getOrNull(index - 1)?.value?.timeMs,
            lines[index].value.timeMs,
        )
        if (!filteredLinesSorted) {
            return lines.indices.lastOrNull { activation(it) <= sungAtMs } ?: -1
        }
        var low = 0
        var high = lines.size
        while (low < high) {
            val mid = (low + high) / 2
            if (activation(mid) <= sungAtMs) {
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

    /** A conversion's cache key: the ask its original was made under, plus the target. */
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

    /** The player's lookup, asked from here only when the player has not already answered it. */
    private fun fetchLyricsIfNeeded(forSong: Song?, forceRetry: Boolean = false) {
        val id = forSong?.videoId ?: return
        val sources = if (AppSettings.syncedLyrics.value) {
            AppSettings.lyricsSources.value
        } else {
            emptySet()
        }
        if (sources.isEmpty()) return
        val askKey = lyricsAskKey(id)
        if (askKey in lyricsInFlight) return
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
        if (duration <= 0L && forSong.localUri == null) return
        lyricsInFlight += askKey
        val localUri = forSong.localUri
        lyricsJob = scope.launch {
            var embeddedPlain: List<LyricLine>? = null
            if (localUri != null) {
                EmbeddedLyrics.forUri(context, localUri)
                    ?.let { embedded ->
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
                if (embeddedPlain != null && song?.videoId == id) {
                    lyricRenderKey = ""
                    refresh()
                }
            }
            if (duration <= 0L) {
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
            val selected = found?.takeIf {
                embeddedPlain == null || EmbeddedLyrics.isSynced(it)
            } ?: embeddedPlain
            when {
                selected == null -> {
                    linesByAsk.remove(askKey)
                    lyricsMissedUnder[askKey] = duration
                }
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
        val askKey = currentAskKey()
        if (askKey != null) {
            modeAttempted.removeAll { it.contains("|$askKey|") }
        }
        lyricRenderKey = ""
        updateLyricButtons()
        ensureModeLines()
        refresh()
    }

    /** Translated or romanized lines for the playing track. */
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

    /** Height of one context row, scaled by the system font size: 36dp for the 18sp words. */
    private fun lyricRowHeightDp(): Float = 36f * lyricFontScale()

    /** The sung line's fixed row: two lines of 24sp at the 1.18 leading the view is set with. */
    private fun activeRowHeightDp(): Float = 72f * lyricFontScale()

    /** The conversion line's fixed row under the sung line: 26dp for the 13sp words. */
    private fun subRowHeightDp(): Float = 26f * lyricFontScale()

    /** Clear space held above and below the conversion row. */
    private fun subGapDp(): Float = 6f * lyricFontScale()

    /** Everything the conversion line occupies under the sung line, row and gaps together. */
    private fun subBlockHeightDp(): Float =
        subRowHeightDp() + 2f * subGapDp()

    /** Everything in the card that is not a context row, in dp. */
    private fun lyricChromeHeightDp(): Float {
        val conversion = if (lyricMode == AmbientLyricMode.ORIGINAL) {
            0f
        } else {
            2f * subBlockHeightDp()
        }
        return 197f + activeRowHeightDp() + conversion
    }

    /** How many original lines the card shows at its current height. */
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

    /** While a conversion hangs under the sung line. */
    private fun applyLyricConversionPadding() {
        val top = if (lyricMode == AmbientLyricMode.ORIGINAL) {
            0
        } else {
            dp(subBlockHeightDp())
        }
        lyricContainer?.let { container ->
            if (container.paddingTop != top) {
                container.setPadding(0, top, 0, 0)
            }
        }
    }

    /** The karaoke window: the card's rows split around the sung line by [layoutLyricRows]. */
    private fun updateLyricWindow(positionMs: Long, palette: FloatingPalette) {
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
            paintedCentre = Int.MIN_VALUE
            return
        }
        val sungAtMs = lyricWordPositionMs(positionMs, AppSettings.lyricsOffsetMs.value)
        val lineAtMs = sungAtMs + LYRIC_LINE_LEAD_BEYOND_WORD_MS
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
        val motionStyle = AppSettings.lyricMotionStyle.value
        val sweep = sung.isWordSynced || sung.timingSource?.isWordSynced == true
        val sungEffective = if (
            motionStyle != LyricMotionStyle.KaraokeSweep && sung.words.isEmpty()
        ) {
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
        val nextStartMs = lines.getOrNull(current + 1)?.value?.timeMs
        val sweepAtMs = lyricSweepPositionMs(
            sungAtMs, sungEffective.timeMs,
            sungEffective.words.lastOrNull()?.endMs ?: sungEffective.endMs,
            sungEffective.words.lastOrNull()?.startMs ?: sungEffective.timeMs,
            nextStartMs,
        )
        val revealed = if (motionSweep) {
            sungEffective.revealedChars(sweepAtMs)
        } else {
            -1f
        }
        val subRevealed = if (sweep && sub != null) {
            sub.revealedChars(sweepAtMs)
        } else {
            -1f
        }
        val totalLines = lyricLineCount()
        lastLyricLineCount = totalLines
        val centre = (current + lyricScrollOffsetLines.roundToInt())
            .coerceIn(0, lines.lastIndex)
        val centreLine = lines[centre].value
        val forced = lyricRenderKey.isEmpty()
        val motionBucket = if (
            motionStyle != LyricMotionStyle.KaraokeSweep &&
            sungAtMs >= sung.timeMs && sungAtMs < sungEffective.endMs + 700L
        ) {
            sungAtMs / KARAOKE_POLL_MS
        } else {
            -1L
        }
        val wordsStarted = sungEffective.words.count { sungAtMs >= it.startMs }
        val key = "window|$askKey|$lyricMode|$current|$centre|$totalLines|${sung.text}|" +
            "$motionStyle|$motionBucket|$wordsStarted|" +
            "${revealed.toInt()}|${((revealed % 1f) * 4f).toInt()}|" +
            "${sub?.text}|${subRevealed.toInt()}|" +
            "${((subRevealed % 1f) * 4f).toInt()}"
        if (key == lyricRenderKey) return
        lyricRenderKey = key
        val windowMoved = forced || centre != paintedCentre ||
            totalLines != paintedTotalLines || askKey != paintedAskKey
        if (windowMoved) {
            val (beforeCount, afterCount) = layoutLyricRows(totalLines)
            val firstShown = previousLyricViews.size - beforeCount
            for (index in 0 until beforeCount) {
                previousLyricViews[firstShown + index].setContextText(
                    lines.getOrNull(centre - beforeCount + index)
                        ?.value?.text.orEmpty(),
                )
            }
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
        val naturalStep = playing && !scrubbing && popupOpen &&
            centre == current && lyricScrollOffsetLines == 0f &&
            !lyricTouchDown &&
            lineAtMs >= sung.timeMs &&
            lastSungAskKey == askKey && current == lastSungIndex + 1
        lastSungAskKey = askKey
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

    /** Arms the next line change on its own timestamp, ambient's boundary wake. */
    private fun scheduleLyricBoundary(
        askKey: String?,
        lines: List<IndexedValue<LyricLine>>,
        current: Int,
        sungAtMs: Long,
        eligible: Boolean,
    ) {
        val nextIndex = if (
            sungAtMs < lyricLineActivationMs(null, lines.first().value.timeMs)
        ) {
            0
        } else {
            current + 1
        }
        val next = lines.getOrNull(nextIndex)?.value
        if (!playing || !popupOpen || scrubbing || next == null) {
            cancelLyricBoundary()
            if (scrubbing || !popupOpen) cancelLyricLineTransition()
            return
        }
        val speed = playbackSpeed()
        val now = SystemClock.uptimeMillis()
        val sungAtNow = extrapolatedSungAtMs(sungAtMs, now, speed)
        val activationMs = lyricLineActivationMs(
            lines.getOrNull(nextIndex - 1)?.value?.timeMs, next.timeMs,
        )
        val remainingMs = ((activationMs - sungAtNow) / speed).roundToLong()
        if (remainingMs <= 0L) {
            cancelLyricBoundary()
            return
        }
        val key = "$askKey|$nextIndex|${next.timeMs}"
        val boundaryUptimeMs = now + remainingMs
        if (key == lyricBoundaryKey &&
            eligible == boundaryArmedEligible &&
            abs(boundaryUptimeMs - lyricBoundaryUptimeMs) <=
            LYRIC_BOUNDARY_REARM_TOLERANCE_MS
        ) {
            return
        }
        lyricBoundaryKey = key
        lyricBoundaryAskKey = askKey
        lyricBoundaryNextIndex = nextIndex
        lyricBoundaryUptimeMs = boundaryUptimeMs
        handler.removeCallbacks(lyricBoundary)
        handler.postAtTime(lyricBoundary, boundaryUptimeMs)
        boundaryArmedEligible = eligible
    }

    /** Arms the next word onset under a motion style on its own timestamp. */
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
            line.words.firstOrNull { it.startMs + 90L > sungAtMs }
        }
        if (next == null) {
            cancelMotionWordOnset()
            return
        }
        val speed = playbackSpeed()
        val now = SystemClock.uptimeMillis()
        val sungAtNow = extrapolatedSungAtMs(sungAtMs, now, speed)
        val remainingMs = ((next.startMs - 90L - sungAtNow) / speed).roundToLong()
        if (remainingMs <= 0L) {
            cancelMotionWordOnset()
            return
        }
        val key = "$askKey|${line.timeMs}|${next.startMs}|$motionStyle"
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
        val ageMs = nowUptimeMs - lyricAnchorUptimeMs
        if (ageMs < 0L) return sungAtMs
        return lyricWordPositionMs(
            lyricAnchorPositionMs + (ageMs * speed).roundToLong(),
            AppSettings.lyricsOffsetMs.value,
        )
    }

    private fun cancelLyricBoundary() {
        handler.removeCallbacks(lyricBoundary)
        lyricBoundaryKey = null
        lyricBoundaryAskKey = null
        lyricBoundaryNextIndex = -1
        lyricBoundaryUptimeMs = 0L
        boundaryArmedEligible = null
    }

    /** The line change as one continuous roll, ambient's own, precise rather than approximate. */
    private fun animateLyricLineChange(nextGapMs: Long?) {
        val container = lyricContainer ?: return
        val sung = lyricView ?: return
        val slots = mutableListOf<View>()
        for (view in previousLyricViews) {
            if (view.visibility == View.VISIBLE) slots += view
        }
        val centre = slots.size
        slots += sung
        for (view in nextLyricViews) {
            if (view.visibility == View.VISIBLE) slots += view
        }
        if (slots.isEmpty()) return
        val sub = subLyricView?.takeIf { it.visibility == View.VISIBLE }

        val laidOut = slots.all { it.height > 0 }
        val centres = if (laidOut) {
            slots.map { it.top + it.height / 2f }
        } else {
            var top = 0f
            slots.mapIndexed { slot, view ->
                val height = view.layoutParams?.height
                    ?.takeIf { it > 0 }?.toFloat()
                    ?: dp(lyricRowHeightDp()).toFloat()
                (top + height / 2f).also {
                    top += height
                    if (slot == centre && sub != null) {
                        top += dp(subBlockHeightDp()).toFloat()
                    }
                }
            }
        }

        val prevTranslation = slots.map { it.translationY }
        val prevScale = slots.map { it.scaleX }
        val prevAlpha = slots.map { it.alpha }
        lyricLineAnimator?.let { previous ->
            previous.removeAllUpdateListeners()
            previous.removeAllListeners()
            previous.cancel()
        }
        lyricLineAnimator = null
        container.translationY = 0f

        fun colourAlpha(slot: Int): Float =
            when (abs(slot - centre)) {
                0 -> 1f
                1 -> 0.75f
                else -> 0.55f
            }
        fun textSizeOf(view: View): Float =
            (view as? TextView)?.textSize?.takeIf { it > 0f } ?: 1f

        val count = slots.size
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
                    textSizeOf(slots[source]) * prevScale[source] /
                        textSizeOf(slots[slot])
                    ).coerceIn(0.55f, 1.55f)
                startAlpha[slot] = (
                    colourAlpha(source) * prevAlpha[source] /
                        colourAlpha(slot)
                    ).coerceIn(0f, 1f)
            } else {
                val pitch = if (count > 1) {
                    centres[count - 1] - centres[count - 2]
                } else {
                    (slots[slot].height.takeIf { it > 0 }
                        ?: dp(activeRowHeightDp())) * 0.55f
                }
                startY[slot] = pitch + prevTranslation[slot]
                startScale[slot] = 1f
                startAlpha[slot] = 0f
            }
            delays[slot] = abs(slot - centre) * LYRIC_FAN_STEP_MS
            val view = slots[slot]
            view.pivotX = view.width / 2f
            view.pivotY = view.height / 2f
            view.translationY = startY[slot]
            view.scaleX = startScale[slot]
            view.scaleY = startScale[slot]
            view.alpha = startAlpha[slot]
        }
        sub?.apply {
            pivotX = width / 2f
            pivotY = height / 2f
            translationY = startY[centre]
            scaleX = startScale[centre]
            scaleY = startScale[centre]
            alpha = startAlpha[centre]
        }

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
                    val view = slots[slot]
                    view.translationY = startY[slot] * (1f - fraction)
                    val scale = startScale[slot] +
                        (1f - startScale[slot]) * fraction
                    view.scaleX = scale
                    view.scaleY = scale
                    view.alpha = startAlpha[slot] +
                        (1f - startAlpha[slot]) * fraction
                }
                sub?.let { view ->
                    val local = (elapsedMs / settleMs).coerceIn(0f, 1f)
                    val fraction = easing.getInterpolation(local)
                    view.translationY = startY[centre] * (1f - fraction)
                    val scale = startScale[centre] +
                        (1f - startScale[centre]) * fraction
                    view.scaleX = scale
                    view.scaleY = scale
                    view.alpha = startAlpha[centre] +
                        (1f - startAlpha[centre]) * fraction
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
        lyricContainer?.translationY = 0f
        for (view in previousLyricViews) view.resetSlotTransform()
        lyricView?.resetSlotTransform()
        subLyricView?.resetSlotTransform()
        for (view in nextLyricViews) view.resetSlotTransform()
    }

    private fun View.resetSlotTransform() {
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

    /** Stops a line roll and its timers and leaves the window at rest. */
    private fun cancelLyricLineTransition() {
        cancelLyricBoundary()
        lyricLineAnimator?.let { animator ->
            animator.removeAllUpdateListeners()
            animator.removeAllListeners()
            animator.cancel()
        }
        lyricLineAnimator = null
        resetLyricSlotTransforms()
    }

    /** Plain words on a row, set only when they actually change. */
    private fun TextView.setPlainText(
        value: String,
        karaoke: SpannableString?,
    ) {
        if (text === karaoke || text?.toString() != value) {
            text = value
        }
    }

    /** A line mid-sweep: sung characters in full white, the rest held back. */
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

    /** The shared motion style as spans on the sung row. */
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
        private const val KARAOKE_POLL_MS = 50L
        private const val LYRIC_CLOCK_DRIFT_MS = 150L
        private const val LYRIC_CLOCK_SLEW_MIN_MS = 24L
        private const val LYRIC_CLOCK_STALL_MS = 120L
        private const val LYRIC_BOUNDARY_REARM_TOLERANCE_MS = 8L
        private const val LYRIC_LINE_CHANGE_MS = 400L
        private const val LYRIC_LINE_CHANGE_MIN_MS = 240L
        private const val LYRIC_FAN_STEP_MS = 16L
        private const val LYRIC_SCROLL_IDLE_MS = 2_500L
        private const val POPUP_POLL_MS = 250L
        private const val IDLE_POLL_MS = 600L
        private const val WRAP = WindowManager.LayoutParams.WRAP_CONTENT
        private const val SpannedFlag = Spannable.SPAN_EXCLUSIVE_EXCLUSIVE
    }
}

/** The popup's corner resize grip: a small triangle of dots. */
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
        paint.color = if (isChecked) checkedThumb else Color.WHITE
        canvas.drawCircle(thumbX, height / 2f, thumbRadius, paint)
    }
}
