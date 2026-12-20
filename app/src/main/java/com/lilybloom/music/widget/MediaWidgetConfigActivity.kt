package com.lilybloom.music.widget

import android.app.Activity
import android.appwidget.AppWidgetManager
import android.content.Intent
import android.content.res.Configuration
import android.graphics.Color
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.os.Bundle
import android.view.Gravity
import android.view.View
import android.view.ViewGroup
import android.widget.Button
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.ScrollView
import android.widget.Switch
import android.widget.TextView
import coil3.SingletonImageLoader
import coil3.request.ImageRequest
import coil3.request.SuccessResult
import coil3.toBitmap
import coil3.size.Precision
import com.lilybloom.music.R
import com.lilybloom.music.data.model.CARD_ART_PX
import com.lilybloom.music.data.model.artworkAt

/**
 * The setup screen the launcher shows when a widget is placed, and again
 * when a placed widget is reconfigured where the host supports it
 * (`widgetFeatures="reconfigurable"` in the provider XML).
 *
 * One screen for every widget type and size: the choices are the same
 * shape — style, glass tint, size variant where the widget has sizes,
 * the lyric line, and which of Like / Shuffle / Ambient sit beside the
 * transport — and they are saved per widget id ([MediaWidgetConfig]),
 * so two instances of the same widget can look different. The preview
 * at the top follows the choices with the track that is actually
 * playing, or the placeholder when nothing has.
 *
 * The result contract is the platform's: [Activity.RESULT_CANCELED] is
 * set before anything is drawn, so backing out of a fresh placement
 * removes the widget and backing out of a reconfigure keeps the old
 * choices. Done saves, redraws every widget (this instance included —
 * with a configure activity the host does not call `onUpdate` on
 * placement, so this redraw is the first draw), and answers
 * [Activity.RESULT_OK] with the widget id.
 *
 * Plain views rather than Compose: this screen is reached from the
 * launcher with the app possibly cold, and it should be up before the
 * rest of the app would be. Colours follow the system light/dark mode,
 * like the widgets themselves.
 */
class MediaWidgetConfigActivity : Activity() {

    private var widgetId: Int = AppWidgetManager.INVALID_APPWIDGET_ID
    private var pill: Boolean = false
    private lateinit var config: MediaWidgetConfig

    private val dark: Boolean
        get() = (resources.configuration.uiMode and Configuration.UI_MODE_NIGHT_MASK) ==
            Configuration.UI_MODE_NIGHT_YES

    private val ink: Int get() = if (dark) Color.WHITE else 0xFF111318.toInt()
    private val inkSoft: Int get() = if (dark) 0xB3FFFFFF.toInt() else 0xB3111318.toInt()
    private val surface: Int get() = if (dark) 0xFF1B1E26.toInt() else Color.WHITE
    private val page: Int get() = if (dark) 0xFF0B0D12.toInt() else 0xFFF2F3F7.toInt()
    private val accent: Int get() = 0xFF7C6CF0.toInt()

    private lateinit var previewArt: ImageView
    private lateinit var previewBand: LinearLayout
    private lateinit var previewTitle: TextView
    private lateinit var previewLyric: TextView
    private lateinit var previewButtons: LinearLayout
    private val chipGroups = mutableListOf<() -> Unit>()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setResult(RESULT_CANCELED)
        widgetId = intent?.extras?.getInt(
            AppWidgetManager.EXTRA_APPWIDGET_ID,
            AppWidgetManager.INVALID_APPWIDGET_ID,
        ) ?: AppWidgetManager.INVALID_APPWIDGET_ID
        if (widgetId == AppWidgetManager.INVALID_APPWIDGET_ID) {
            finish()
            return
        }
        val provider = runCatching {
            AppWidgetManager.getInstance(this).getAppWidgetInfo(widgetId)?.provider?.className
        }.getOrNull().orEmpty()
        pill = provider.endsWith("MediaWidgetPill")
        config = MediaWidgetConfig.load(this, widgetId, pill)
        window.statusBarColor = page
        setContentView(buildLayout(provider))
        refreshPreview()
    }

    // ---- layout ----

    private fun dp(value: Int): Int = (value * resources.displayMetrics.density).toInt()

    private fun rounded(color: Int, radiusDp: Int): GradientDrawable =
        GradientDrawable().apply {
            setColor(color)
            cornerRadius = dp(radiusDp).toFloat()
        }

    private fun buildLayout(provider: String): View {
        val label = when {
            pill -> R.string.widget_pill_label
            provider.endsWith("MediaWidgetSquare") -> R.string.widget_square_label
            provider.endsWith("MediaWidgetLarge") -> R.string.widget_large_label
            else -> R.string.widget_wide_label
        }
        val column = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            setPadding(dp(20), dp(28), dp(20), dp(20))
        }
        column.addView(TextView(this).apply {
            text = getString(R.string.appearance)
            textSize = 26f
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
            setTextColor(ink)
        })
        column.addView(TextView(this).apply {
            text = getString(label)
            textSize = 14f
            setTextColor(inkSoft)
            setPadding(0, dp(4), 0, dp(18))
        })
        column.addView(buildPreview())
        column.addView(section(R.string.widget_config_style))
        column.addView(chips(
            options = listOf(
                WidgetStyle.AUTO to R.string.system,
                WidgetStyle.ARTWORK to R.string.widget_artwork,
                WidgetStyle.VINYL to R.string.vinyl_artwork,
                WidgetStyle.MINIMAL to R.string.widget_config_minimal,
            ),
            selected = { config.style },
            onSelect = { config = config.copy(style = it) },
        ))
        column.addView(section(R.string.liquid_glass))
        column.addView(chips(
            options = listOf(
                WidgetGlass.AUTO to R.string.system,
                WidgetGlass.DARK to R.string.dark,
                WidgetGlass.LIGHT to R.string.light,
                WidgetGlass.CLEAR to R.string.clear,
            ),
            selected = { config.glass },
            onSelect = { config = config.copy(glass = it) },
        ))
        if (!pill) {
            column.addView(section(R.string.widget_config_size))
            column.addView(chips(
                options = listOf(
                    WidgetVariant.AUTO to R.string.system,
                    WidgetVariant.COMPACT to R.string.widget_config_compact,
                    WidgetVariant.WIDE to R.string.widget_config_wide,
                    WidgetVariant.LARGE to R.string.widget_config_large,
                ),
                selected = { config.variant },
                onSelect = { config = config.copy(variant = it) },
            ))
        }
        column.addView(section(R.string.buttons))
        column.addView(card {
            addView(toggle(R.string.synced_lyrics, config.showLyrics) {
                config = config.copy(showLyrics = it)
            })
            addView(divider())
            addView(toggle(R.string.like, config.showLike) {
                config = config.copy(showLike = it)
            })
            addView(divider())
            addView(toggle(R.string.shuffle, config.showShuffle) {
                config = config.copy(showShuffle = it)
            })
            addView(divider())
            addView(toggle(R.string.ambient_display, config.showAmbient) {
                config = config.copy(showAmbient = it)
            })
        })
        column.addView(LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.END
            setPadding(0, dp(22), 0, 0)
            addView(Button(this@MediaWidgetConfigActivity).apply {
                text = getString(R.string.cancel)
                setTextColor(inkSoft)
                background = rounded(Color.TRANSPARENT, 20)
                setPadding(dp(20), 0, dp(20), 0)
                setOnClickListener { finish() }
            })
            addView(Button(this@MediaWidgetConfigActivity).apply {
                text = getString(R.string.done)
                setTextColor(Color.WHITE)
                background = rounded(accent, 20)
                setPadding(dp(28), 0, dp(28), 0)
                layoutParams = LinearLayout.LayoutParams(
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                    ViewGroup.LayoutParams.WRAP_CONTENT,
                ).apply { marginStart = dp(10) }
                setOnClickListener { save() }
            })
        })
        return ScrollView(this).apply {
            setBackgroundColor(page)
            addView(column)
        }
    }

    private fun section(title: Int): TextView = TextView(this).apply {
        text = getString(title)
        textSize = 13f
        typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        setTextColor(inkSoft)
        setPadding(dp(4), dp(20), 0, dp(8))
    }

    private fun card(fill: LinearLayout.() -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            background = rounded(surface, 20)
            setPadding(dp(16), dp(6), dp(16), dp(6))
            fill()
        }

    private fun divider(): View = View(this).apply {
        layoutParams = LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, 1)
        setBackgroundColor(if (dark) 0x1FFFFFFF else 0x14000000)
    }

    private fun toggle(title: Int, checked: Boolean, onChange: (Boolean) -> Unit): LinearLayout =
        LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER_VERTICAL
            setPadding(0, dp(10), 0, dp(10))
            addView(TextView(this@MediaWidgetConfigActivity).apply {
                text = getString(title)
                textSize = 16f
                setTextColor(ink)
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
            })
            addView(Switch(this@MediaWidgetConfigActivity).apply {
                isChecked = checked
                setOnCheckedChangeListener { _, value ->
                    onChange(value)
                    refreshPreview()
                }
            })
        }

    private fun <T> chips(
        options: List<Pair<T, Int>>,
        selected: () -> T,
        onSelect: (T) -> Unit,
    ): LinearLayout {
        val row = LinearLayout(this).apply { orientation = LinearLayout.HORIZONTAL }
        val buttons = options.map { (value, title) ->
            TextView(this).apply {
                text = getString(title)
                textSize = 14f
                gravity = Gravity.CENTER
                setPadding(dp(6), dp(9), dp(6), dp(9))
                layoutParams = LinearLayout.LayoutParams(0, ViewGroup.LayoutParams.WRAP_CONTENT, 1f)
                    .apply { marginEnd = dp(8) }
                setOnClickListener {
                    onSelect(value)
                    chipGroups.forEach { it() }
                    refreshPreview()
                }
            }.also { row.addView(it) }
        }
        chipGroups += {
            options.forEachIndexed { index, (value, _) ->
                val on = value == selected()
                buttons[index].background = rounded(if (on) accent else surface, 16)
                buttons[index].setTextColor(if (on) Color.WHITE else ink)
            }
        }
        chipGroups.last()()
        return row
    }

    // ---- preview ----

    private fun buildPreview(): View {
        val snapshot = MediaWidgetSnapshot.load(this)
        previewArt = ImageView(this).apply {
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.MATCH_PARENT,
            )
            scaleType = ImageView.ScaleType.CENTER_CROP
            contentDescription = getString(R.string.widget_artwork)
        }
        snapshot.artworkUrl?.let { url ->
            val request = ImageRequest.Builder(this)
                .data(url.artworkAt(CARD_ART_PX) ?: url)
                .size(CARD_ART_PX)
                .precision(Precision.EXACT)
                .build()
            Thread {
                val result = runCatching {
                    kotlinx.coroutines.runBlocking {
                        SingletonImageLoader.get(this@MediaWidgetConfigActivity).execute(request)
                    }
                }.getOrNull()
                val bitmap = (result as? SuccessResult)?.image?.toBitmap()
                if (bitmap != null) {
                    runOnUiThread { if (!isFinishing && !isDestroyed) previewArt.setImageBitmap(bitmap) }
                }
            }.start()
        }
        previewTitle = TextView(this).apply {
            text = if (snapshot.hasTrack) snapshot.title else getString(R.string.widget_preview_title)
            textSize = 16f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
            typeface = Typeface.create("sans-serif-medium", Typeface.NORMAL)
        }
        previewLyric = TextView(this).apply {
            text = snapshot.lyricLine.takeIf { it.isNotBlank() }
                ?.let { "♪ $it" } ?: getString(R.string.widget_preview_artist)
            textSize = 13f
            maxLines = 1
            ellipsize = android.text.TextUtils.TruncateAt.END
        }
        previewButtons = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL
            gravity = Gravity.CENTER
            setPadding(0, dp(6), 0, 0)
        }
        previewBand = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL
            gravity = Gravity.CENTER_HORIZONTAL
            setPadding(dp(16), dp(10), dp(16), dp(10))
            layoutParams = FrameLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                ViewGroup.LayoutParams.WRAP_CONTENT,
                Gravity.BOTTOM,
            )
            addView(previewTitle)
            addView(previewLyric)
            addView(previewButtons)
        }
        return FrameLayout(this).apply {
            layoutParams = LinearLayout.LayoutParams(
                ViewGroup.LayoutParams.MATCH_PARENT,
                dp(if (pill) 96 else 190),
            )
            background = rounded(if (dark) 0xFF232733.toInt() else 0xFFD8DEEA.toInt(), 24)
            clipToOutline = true
            outlineProvider = object : android.view.ViewOutlineProvider() {
                override fun getOutline(view: View, outline: android.graphics.Outline) {
                    outline.setRoundRect(0, 0, view.width, view.height, dp(24).toFloat())
                }
            }
            addView(previewArt)
            addView(previewBand)
        }
    }

    private fun refreshPreview() {
        if (!::previewArt.isInitialized) return
        val snapshot = MediaWidgetSnapshot.load(this)
        val effectiveDark = when (config.glass) {
            WidgetGlass.DARK -> true
            WidgetGlass.LIGHT -> false
            WidgetGlass.AUTO, WidgetGlass.CLEAR -> dark
        }
        previewArt.visibility = if (config.style == WidgetStyle.MINIMAL) View.INVISIBLE else View.VISIBLE
        previewBand.background = when (config.glass) {
            WidgetGlass.CLEAR -> null
            else -> rounded(
                if (effectiveDark) 0x66000000 else 0x66FFFFFF,
                0,
            )
        }
        val previewInk = if (effectiveDark) Color.WHITE else 0xFF111318.toInt()
        previewTitle.setTextColor(previewInk)
        previewTitle.gravity = Gravity.CENTER
        previewLyric.setTextColor(if (effectiveDark) 0xCCFFFFFF.toInt() else 0xCC111318.toInt())
        previewLyric.gravity = Gravity.CENTER
        previewLyric.visibility = if (config.showLyrics) View.VISIBLE else View.GONE
        previewButtons.removeAllViews()
        val icons = mutableListOf<Int>()
        if (config.showLike) icons += R.drawable.ic_widget_star
        icons += R.drawable.ic_widget_previous
        icons += if (snapshot.isPlaying) R.drawable.ic_widget_pause else R.drawable.ic_widget_play
        icons += R.drawable.ic_widget_next
        if (config.showShuffle) icons += R.drawable.ic_widget_shuffle
        if (config.showAmbient) icons += R.drawable.ic_widget_ambient
        for (icon in icons) {
            previewButtons.addView(ImageView(this).apply {
                setImageResource(icon)
                setColorFilter(previewInk)
                layoutParams = LinearLayout.LayoutParams(dp(40), dp(40))
                setPadding(dp(9), dp(9), dp(9), dp(9))
            })
        }
    }

    private fun save() {
        MediaWidgetConfig.save(this, widgetId, config)
        // With a configure activity the host skips onUpdate at placement,
        // so this refresh is the widget's first draw as well as the
        // reconfigure redraw.
        MediaWidget.refresh(this)
        setResult(
            RESULT_OK,
            Intent().putExtra(AppWidgetManager.EXTRA_APPWIDGET_ID, widgetId),
        )
        finish()
    }
}
