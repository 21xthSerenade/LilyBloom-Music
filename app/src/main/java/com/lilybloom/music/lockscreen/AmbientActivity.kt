package com.lilybloom.music.lockscreen

import android.app.Activity
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.SharedPreferences
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.SystemClock
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.ImageButton
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ProgressBar
import android.widget.Space
import android.widget.TextView
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.CachePolicy
import coil3.request.SuccessResult
import coil3.request.allowHardware
import coil3.size.Precision
import coil3.toBitmap
import com.lilybloom.music.R
import com.lilybloom.music.data.ArtworkSharpen
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.PLAYER_ART_PX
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
 * The ambient lock screen: the whole display becomes a compact music
 * player over the artwork, full-bleed.
 *
 * Not floating lyrics, and not a takeover of the phone's real
 * always-on display — that surface belongs to the system and the OEM,
 * and the media card there is LilyBloom's presence on it. This is the
 * player a listener opens from a widget's ambient button and leaves
 * over the lock screen ([android.R.attr.showWhenLocked] in the
 * manifest): clock and date at the top the way a lock screen carries
 * them, the running lyric in the centre, title and artist, progress
 * with times, previous / play-pause / next with Like and Shuffle
 * beside them, and at the very foot the row of notification icons —
 * other apps' live notifications as their app icons, when the
 * optional notification access is granted ([AmbientNotifications]).
 * Without that access the row is simply absent and everything else
 * works the same; it is an extra, never a gate.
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
 * go through [MediaWidgetActions]' PendingIntents, the same
 * bind-the-session path the widget buttons use.
 */
class AmbientActivity : Activity() {

    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val handler = Handler(Looper.getMainLooper())

    private lateinit var background: ImageView
    private lateinit var clock: TextView
    private lateinit var date: TextView
    private lateinit var lyric: TextView
    private lateinit var title: TextView
    private lateinit var artist: TextView
    private lateinit var progress: ProgressBar
    private lateinit var elapsed: TextView
    private lateinit var duration: TextView
    private lateinit var toggle: ImageButton
    private lateinit var like: ImageButton
    private lateinit var shuffle: ImageButton
    private lateinit var notificationRow: LinearLayout

    private var snapshot: MediaWidgetSnapshot = MediaWidgetSnapshot.EMPTY
    private var artworkKey: String? = null
    private var pausedSinceMs: Long = 0L
    private var notificationKey: List<String> = emptyList()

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
    // it is up ends it the same way.
    private val unlockReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context, intent: Intent) {
            if (intent.action == Intent.ACTION_USER_PRESENT) finish()
        }
    }

    private val ambientPrefsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            handler.post {
                if (!AmbientPreferences.isEnabled(this) && !isFinishing) finish()
            }
        }

    private val notificationsListener =
        SharedPreferences.OnSharedPreferenceChangeListener { _, _ ->
            handler.post { if (!isFinishing && !isDestroyed) refreshNotifications() }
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

    override fun onResume() {
        super.onResume()
        // Up and resumed: the alert that launched this screen has
        // done its job, and no second one should stack behind it.
        AmbientFullScreen.isShowing = true
        AmbientFullScreen.cancel(this)
        handler.removeCallbacks(ticker)
        handler.post(ticker)
    }

    override fun onPause() {
        AmbientFullScreen.isShowing = false
        handler.removeCallbacks(ticker)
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
        MediaWidgetSnapshot.prefs(this).unregisterOnSharedPreferenceChangeListener(prefsListener)
        AmbientNotifications.prefs(this)
            .unregisterOnSharedPreferenceChangeListener(notificationsListener)
        AmbientPreferences.prefs(this)
            .unregisterOnSharedPreferenceChangeListener(ambientPrefsListener)
        runCatching { unregisterReceiver(unlockReceiver) }
        scope.cancel()
        super.onDestroy()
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
        // The lyric owns the centre of the screen.
        lyric = TextView(this).apply {
            setTextColor(Color.WHITE)
            textSize = 26f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            gravity = Gravity.CENTER
            maxLines = 3
            ellipsize = android.text.TextUtils.TruncateAt.END
            setShadowLayer(14f, 0f, 2f, 0x80000000.toInt())
            setPadding(dp(8), 0, dp(8), 0)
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

        like = transportButton(R.drawable.ic_widget_star, R.string.like, MediaWidgetActions.ACTION_LIKE, 48)
        shuffle = transportButton(
            R.drawable.ic_widget_shuffle, R.string.shuffle_off, MediaWidgetActions.ACTION_SHUFFLE, 48,
        )
        toggle = transportButton(R.drawable.ic_widget_play, R.string.widget_play, MediaWidgetActions.ACTION_TOGGLE, 72)
        val transport = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
            ).apply { topMargin = dp(10) }
            addView(like)
            addView(transportButton(R.drawable.ic_widget_previous, R.string.widget_previous, MediaWidgetActions.ACTION_PREVIOUS, 60))
            addView(toggle)
            addView(transportButton(R.drawable.ic_widget_next, R.string.widget_next, MediaWidgetActions.ACTION_NEXT, 60))
            addView(shuffle)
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
            addView(lyric)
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
            setOnClickListener { finish() }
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
            // A tap anywhere that is not a button leaves. On a lock
            // screen that is the whole gesture vocabulary worth having.
            // The column gets the listener too: it covers the frame,
            // and on some OEM builds its children swallow the tap
            // before the frame ever sees it.
            setOnClickListener { finish() }
            column.setOnClickListener { finish() }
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
                // The widget buttons' own PendingIntent: binds the
                // session and sends the command, without this activity
                // needing a controller connection of its own.
                runCatching { MediaWidgetActions.pendingIntent(this@AmbientActivity, action).send() }
            }
        }

    // ---- state ----

    private fun refresh() {
        if (!::title.isInitialized) return
        snapshot = MediaWidgetSnapshot.load(this)
        val hasTrack = snapshot.hasTrack
        title.text = if (hasTrack) snapshot.title else getString(R.string.widget_nothing_played)
        artist.text = snapshot.artist
        artist.visibility = if (snapshot.artist.isBlank()) View.GONE else View.VISIBLE
        lyric.text = snapshot.lyricLine
        lyric.visibility = if (snapshot.lyricLine.isBlank()) View.INVISIBLE else View.VISIBLE
        toggle.setImageResource(MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying))
        toggle.contentDescription = getString(
            MediaWidgetSnapshot.toggleLabelRes(snapshot.isPlaying),
        )
        like.visibility = if (snapshot.canLike) View.VISIBLE else View.INVISIBLE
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
        loadArtwork(snapshot.artworkUrl)
        tick()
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

    /**
     * The artwork as the background, at the player's own rung
     * ([PLAYER_ART_PX]) — full-bleed is the largest this cover is ever
     * drawn, and that rung is the copy the player already fetched, so
     * it shares the disk-cache entry instead of fetching an
     * ambient-sized one of its own. Ambient is one of the three
     * surfaces allowed the sharp treatment (with the poster and the
     * lyric video): the full rung, and an unsharp pass when the source
     * itself is smaller than the screen. While that copy loads, the
     * card-sized copy a list already cached stands in from cache only,
     * soft at full bleed, rather than a black screen on a weak
     * connection; it never triggers a fetch of its own.
     */
    private fun loadArtwork(url: String?) {
        if (url == artworkKey) return
        artworkKey = url
        if (url.isNullOrBlank()) {
            background.setImageDrawable(null)
            return
        }
        scope.launch {
            val loader = SingletonImageLoader.get(this@AmbientActivity)
            val placeholder = ImageRequest.Builder(this@AmbientActivity)
                .data(url.artworkAt(CARD_ART_PX) ?: url)
                .size(CARD_ART_PX)
                .precision(Precision.EXACT)
                .allowHardware(false)
                .networkCachePolicy(CachePolicy.DISABLED)
                .build()
            val cached = withContext(Dispatchers.IO) {
                runCatching { loader.execute(placeholder) }.getOrNull()
            }
            if (artworkKey == url) {
                (cached as? SuccessResult)?.image?.toBitmap()
                    ?.let { background.setImageBitmap(it) }
            }
            val request = ImageRequest.Builder(this@AmbientActivity)
                .data(url.artworkAt(PLAYER_ART_PX) ?: url)
                .size(PLAYER_ART_PX)
                .precision(Precision.EXACT)
                .allowHardware(false)
                .build()
            val result = withContext(Dispatchers.IO) {
                runCatching { loader.execute(request) }.getOrNull()
            }
            // A slower fetch for the previous track must not land over
            // the cover of the one now playing.
            if (artworkKey != url) return@launch
            val bitmap = (result as? SuccessResult)?.image?.toBitmap() ?: return@launch
            // A small embedded cover stretched full-bleed gets its edge
            // contrast back; a full-size one is left alone.
            val drawnPx = maxOf(
                resources.displayMetrics.widthPixels,
                resources.displayMetrics.heightPixels,
            )
            background.setImageBitmap(
                if (bitmap.width < drawnPx && bitmap.height < drawnPx) {
                    ArtworkSharpen.sharpen(bitmap)
                } else {
                    bitmap
                },
            )
        }
    }

    private fun tick() {
        if (!::clock.isInitialized) return
        val nowDate = Date()
        clock.text = SimpleDateFormat(
            if (android.text.format.DateFormat.is24HourFormat(this)) "HH:mm" else "h:mm",
            Locale.getDefault(),
        ).format(nowDate)
        date.text = SimpleDateFormat("EEEE, d MMMM", Locale.getDefault()).format(nowDate)
        val now = SystemClock.elapsedRealtime()
        progress.progress = snapshot.progressAt(now)
        elapsed.text = if (snapshot.durationMs > 0L) {
            MediaWidgetSnapshot.formatTime(snapshot.positionAt(now))
        } else {
            ""
        }
        duration.text = if (snapshot.durationMs > 0L) {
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
    }

    private companion object {
        /**
         * Window brightness while ambient is up. Full-bleed artwork at
         * the old 4% was a black screen; a fifth is a dim lock screen
         * that still reads as ambient beside a bed.
         */
        const val BRIGHTNESS = 0.20f

        const val TICK_MS = 1_000L

        /** How long a paused ambient screen holds the display awake. */
        const val PAUSED_TIMEOUT_MS = 60_000L
    }
}
