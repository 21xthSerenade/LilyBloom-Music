package com.lilybloom.music.lockscreen

import android.app.Activity
import android.content.SharedPreferences
import android.graphics.Color
import android.graphics.Typeface
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.TextView
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.toBitmap
import com.lilybloom.music.R
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.artworkAt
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

/**
 * The ambient always-on display: a black, dim, mostly-empty screen with the
 * clock, a small cover, the track, the running lyric and the transport.
 *
 * What this is not: a takeover of the phone's real always-on display. That
 * surface belongs to the system and the OEM; no app draws on it, and the
 * media card the system already shows there (artwork, title, the lyric
 * line in the session subtitle, transport, progress) is LilyBloom's
 * presence on it. This activity is the manual equivalent for a phone
 * propped on a desk or a bedside table: opened from the large widget's
 * ambient button, shown over the lock screen ([android.R.attr.showWhenLocked]
 * in the manifest), and gone the moment it is dismissed.
 *
 * Battery and burn-in are the design constraints, in that order. The
 * window runs at a few percent brightness on pure black, so an OLED panel
 * lights only the glyphs. The screen is kept on only while something is
 * playing; paused, it lets go after [PAUSED_TIMEOUT_MS] and the phone
 * sleeps as usual. The whole column drifts a few pixels every minute so
 * no glyph sits on the same diodes all night.
 *
 * State comes from [MediaWidgetSnapshot], the same file the widgets read,
 * watched for changes — the playback service already publishes every track
 * change, lyric line and play/pause there, so this screen needs no media
 * controller of its own to stay current. Transport taps go through
 * [MediaWidgetActions]' PendingIntents, the same bind-the-session path the
 * widget buttons use, so nothing here can start playback differently from
 * anywhere else.
 */
class AmbientActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var column: LinearLayout
    private lateinit var clock: TextView
    private lateinit var artwork: ImageView
    private lateinit var title: TextView
    private lateinit var artist: TextView
    private lateinit var lyric: TextView
    private lateinit var progress: ProgressBar
    private lateinit var times: TextView
    private lateinit var toggle: ImageButton
    private lateinit var like: ImageButton

    private var snapshot: MediaWidgetSnapshot = MediaWidgetSnapshot.EMPTY
    private var artworkKey: String? = null
    private var pausedSinceMs: Long = 0L
    private var driftStep: Int = 0

    private val prefsListener = SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
        refresh()
    }

    private val ticker = object : Runnable {
        override fun run() {
            tick()
            handler.postDelayed(this, TICK_MS)
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        if (!AmbientPreferences.isEnabled(this)) {
            finish()
            return
        }
        // Dim enough to read in a dark room and no brighter. A window
        // attribute, not the system setting: leaving restores whatever the
        // listener had.
        window.attributes = window.attributes.apply { screenBrightness = BRIGHTNESS }
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(buildLayout())
        MediaWidgetSnapshot.prefs(this).registerOnSharedPreferenceChangeListener(prefsListener)
        refresh()
    }

    override fun onResume() {
        super.onResume()
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onPause() {
        handler.removeCallbacks(ticker)
        super.onPause()
    }

    override fun onDestroy() {
        MediaWidgetSnapshot.prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener)
        scope.cancel()
        super.onDestroy()
    }

    // ---- layout ----

    private fun buildLayout(): View {
        val density = resources.displayMetrics.density
        fun dp(value: Int) = (value * density).toInt()

        clock = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 56f
            typeface = Typeface.create("sans-serif-light", Typeface.NORMAL)
            gravity = Gravity.CENTER
            includeFontPadding = false
        }
        artwork = ImageView(this).apply {
            layoutParams = LinearLayout.LayoutParams(dp(ART_DP), dp(ART_DP)).apply {
                topMargin = dp(28)
                gravity = Gravity.CENTER_HORIZONTAL
            }
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = getString(R.string.widget_artwork)
            // Rounded by clipping to the outline; a plain rectangle cover
            // reads as a sticker on a black screen.
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(16).toFloat())
                }
            }
        }
        title = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 20f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(20) }
        }
        artist = TextView(this).apply {
            setTextColor(0xB3FFFFFF.toInt())
            textSize = 15f
            gravity = Gravity.CENTER
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(4) }
        }
        lyric = TextView(this).apply {
            setTextColor(0xCCFFFFFF.toInt())
            textSize = 16f
            gravity = Gravity.CENTER
            maxLines = 2
            ellipsize = android.text.TextUtils.TruncateAt.END
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(18) }
        }
        progress = ProgressBar(this, null, android.R.attr.progressBarStyleHorizontal).apply {
            max = MediaWidgetSnapshot.PROGRESS_MAX
            progressDrawable = getDrawable(R.drawable.widget_progress_ambient)
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                dp(3),
            ).apply { topMargin = dp(24) }
        }
        times = TextView(this).apply {
            setTextColor(0x8CFFFFFF.toInt())
            textSize = 12f
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(6) }
        }

        like = transportButton(R.drawable.ic_widget_star, R.string.like, MediaWidgetActions.ACTION_LIKE)
        toggle = transportButton(R.drawable.ic_widget_play, R.string.widget_play, MediaWidgetActions.ACTION_TOGGLE)
        val transport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                LinearLayout.LayoutParams.MATCH_PARENT,
                LinearLayout.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(16) }
            addView(like)
            addView(transportButton(R.drawable.ic_widget_previous, R.string.widget_previous, MediaWidgetActions.ACTION_PREVIOUS))
            addView(toggle)
            addView(transportButton(R.drawable.ic_widget_next, R.string.widget_next, MediaWidgetActions.ACTION_NEXT))
        }

        column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(36), dp(36), dp(36), dp(36))
            addView(clock)
            addView(artwork)
            addView(title)
            addView(artist)
            addView(lyric)
            addView(progress)
            addView(times)
            addView(transport)
        }

        return FrameLayout(this).apply {
            setBackgroundColor(Color.BLACK)
            addView(
                column,
                FrameLayout.LayoutParams(
                    FrameLayout.LayoutParams.MATCH_PARENT,
                    FrameLayout.LayoutParams.MATCH_PARENT,
                ),
            )
            // A tap anywhere that is not a button leaves. On a lock screen
            // that is the whole gesture vocabulary worth having.
            setOnClickListener { finish() }
        }
    }

    private fun transportButton(icon: Int, description: Int, action: String): ImageButton {
        val density = resources.displayMetrics.density
        val size = (56 * density).toInt()
        return ImageButton(this).apply {
            layoutParams = LinearLayout.LayoutParams(size, size)
            setImageResource(icon)
            setBackgroundResource(R.drawable.widget_transport_button)
            contentDescription = getString(description)
            val pad = (14 * density).toInt()
            setPadding(pad, pad, pad, pad)
            setOnClickListener {
                // The widget buttons' own PendingIntent: binds the session
                // and sends the command, without this activity needing a
                // controller connection of its own.
                runCatching { MediaWidgetActions.pendingIntent(this@AmbientActivity, action).send() }
            }
        }
    }

    // ---- state ----

    private fun refresh() {
        snapshot = MediaWidgetSnapshot.load(this)
        val hasTrack = snapshot.hasTrack
        title.text = if (hasTrack) snapshot.title else getString(R.string.widget_nothing_played)
        artist.text = snapshot.artist
        artist.visibility = if (snapshot.artist.isBlank()) View.GONE else View.VISIBLE
        lyric.text = snapshot.lyricLine
        lyric.visibility = if (snapshot.lyricLine.isBlank()) View.GONE else View.VISIBLE
        toggle.setImageResource(
            if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play,
        )
        toggle.contentDescription = getString(
            if (snapshot.isPlaying) R.string.widget_pause else R.string.widget_play,
        )
        like.visibility = if (snapshot.canLike) View.VISIBLE else View.GONE
        like.setImageResource(
            if (snapshot.isLiked) R.drawable.ic_widget_star_filled else R.drawable.ic_widget_star,
        )
        like.contentDescription = getString(
            if (snapshot.isLiked) R.string.remove_from_liked else R.string.like,
        )
        if (snapshot.isPlaying) {
            pausedSinceMs = 0L
            window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        } else if (pausedSinceMs == 0L) {
            pausedSinceMs = SystemClock.elapsedRealtime()
        }
        loadArtwork(snapshot.artworkUrl)
        tick()
    }

    /**
     * The cover at the size it is drawn: [ART_DP] on screen, asked for on
     * the app's existing artwork ladder ([CARD_ART_PX] covers it at any
     * density) so this shares the disk-cache entry the cards already
     * filled instead of fetching an ambient-sized copy of its own.
     */
    private fun loadArtwork(url: String?) {
        if (url == artworkKey) return
        artworkKey = url
        if (url.isNullOrBlank()) {
            artwork.setImageDrawable(null)
            artwork.visibility = View.GONE
            return
        }
        artwork.visibility = View.VISIBLE
        scope.launch {
            val request = ImageRequest.Builder(this@AmbientActivity)
                .data(url.artworkAt(CARD_ART_PX) ?: url)
                .size(CARD_ART_PX)
                .allowHardware(false)
                .build()
            val result = withContext(Dispatchers.IO) {
                runCatching { SingletonImageLoader.get(this@AmbientActivity).execute(request) }.getOrNull()
            }
            // A slower fetch for the previous track must not land over the
            // cover of the one now playing.
            if (artworkKey != url) return@launch
            val bitmap = (result as? SuccessResult)?.image?.toBitmap()
            if (bitmap != null) artwork.setImageBitmap(bitmap)
        }
    }

    private fun tick() {
        if (!::clock.isInitialized) return
        clock.text = SimpleDateFormat("HH:mm", Locale.getDefault()).format(Date())
        val now = SystemClock.elapsedRealtime()
        progress.progress = snapshot.progressAt(now)
        times.text = if (snapshot.durationMs > 0L) {
            "${MediaWidgetSnapshot.formatTime(snapshot.positionAt(now))} / " +
                MediaWidgetSnapshot.formatTime(snapshot.durationMs)
        } else {
            ""
        }
        // Paused long enough: let the phone sleep. The flag is dropped
        // rather than finishing, so a resume from a headset or the
        // notification finds this screen still here when the listener
        // wakes the phone — and refresh() takes the flag back on play.
        if (!snapshot.isPlaying && pausedSinceMs > 0L && now - pausedSinceMs > PAUSED_TIMEOUT_MS) {
            window.clearFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        }
        // Burn-in drift: a few pixels around a small square, one step a
        // minute. Invisible as movement, enough that no glyph is static.
        val step = (now / DRIFT_PERIOD_MS).toInt()
        if (step != driftStep) {
            driftStep = step
            val density = resources.displayMetrics.density
            val offsets = DRIFT_OFFSETS_DP[step.mod(DRIFT_OFFSETS_DP.size)]
            column.translationX = offsets.first * density
            column.translationY = offsets.second * density
        }
    }

    private companion object {
        /** Window brightness while ambient is up: readable, barely lit. */
        const val BRIGHTNESS = 0.04f

        /** The cover's drawn size. Small on purpose: this is a clock that plays music. */
        const val ART_DP = 168

        const val TICK_MS = 1_000L

        /** How long a paused ambient screen holds the display awake. */
        const val PAUSED_TIMEOUT_MS = 60_000L

        const val DRIFT_PERIOD_MS = 60_000L

        val DRIFT_OFFSETS_DP = listOf(
            0f to 0f, 3f to 2f, 5f to -1f, 2f to -4f,
            -2f to -3f, -5f to 1f, -3f to 4f, 1f to 5f,
        )
    }
}
