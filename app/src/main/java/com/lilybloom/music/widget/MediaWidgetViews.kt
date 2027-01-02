package com.lilybloom.music.widget

import android.content.Context
import android.graphics.Bitmap
import android.os.Build
import android.os.SystemClock
import android.util.TypedValue
import android.view.View
import android.widget.RemoteViews
import com.lilybloom.music.R
import com.lilybloom.music.floating.FloatingLyricsPreferences
import com.lilybloom.music.lockscreen.AmbientPreferences

// ---- views ----

internal fun MediaWidget.Companion.viewsImpl(
    context: Context,
    id: Int,
    snapshot: MediaWidgetSnapshot,
    size: MediaWidget.Companion.WidgetSize,
    config: MediaWidgetConfig,
    art: Bitmap?,
    vinyl: Bitmap?,
    partial: Boolean = false,
): RemoteViews {
    val views = RemoteViews(context.packageName, size.layout)
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
        views.setViewLayoutHeight(
            R.id.widget_band, size.bandDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
        )
        for (button in glyphButtons(size.layout)) {
            views.setViewLayoutHeight(
                button, size.buttonDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
            )
            if (size.layout != R.layout.widget_media_compact) {
                views.setViewLayoutWidth(
                    button, size.buttonDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
                )
            }
        }
        views.setViewLayoutWidth(
            R.id.widget_vinyl, size.vinylDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
        )
        views.setViewLayoutHeight(
            R.id.widget_vinyl, size.vinylDp.toFloat(), TypedValue.COMPLEX_UNIT_DIP,
        )
    }
    if (!partial) art?.let { views.setImageViewBitmap(R.id.widget_art, it) }
    val showVinyl = when (config.style) {
        WidgetStyle.VINYL -> true
        WidgetStyle.AUTO -> size.layout == R.layout.widget_media_large
        WidgetStyle.ARTWORK, WidgetStyle.MINIMAL, WidgetStyle.LIQUID_GLASS,
        WidgetStyle.POSTER, WidgetStyle.AMBIENT -> false
    }
    views.setViewVisibility(R.id.widget_vinyl, if (showVinyl) View.VISIBLE else View.GONE)
    if (showVinyl) {
        if (!partial) vinyl?.let { views.setImageViewBitmap(R.id.widget_vinyl, it) }
        val discScale = if (config.style == WidgetStyle.VINYL) 1.14f else 1f
        views.setFloat(R.id.widget_vinyl, "setScaleX", discScale)
        views.setFloat(R.id.widget_vinyl, "setScaleY", discScale)
        views.setFloat(R.id.widget_vinyl, "setRotation", 0f)
    }
    when (config.glass) {
        WidgetGlass.DARK ->
            views.setInt(R.id.widget_band, "setBackgroundResource", R.drawable.widget_glass_band_dark)
        WidgetGlass.LIGHT ->
            views.setInt(R.id.widget_band, "setBackgroundResource", R.drawable.widget_glass_band_light)
        WidgetGlass.CLEAR ->
            views.setInt(R.id.widget_band, "setBackgroundResource", 0)
        WidgetGlass.AUTO -> Unit
    }
    when (config.style) {
        WidgetStyle.POSTER, WidgetStyle.AMBIENT, WidgetStyle.ARTWORK, WidgetStyle.MINIMAL ->
            views.setInt(R.id.widget_band, "setBackgroundResource", 0)
        WidgetStyle.LIQUID_GLASS -> views.setInt(
            R.id.widget_band, "setBackgroundResource",
            if (size.darkMode) R.drawable.widget_glass_band_dark else R.drawable.widget_glass_band_light,
        )
        else -> Unit
    }
    views.setTextViewTextSize(
        R.id.widget_title, TypedValue.COMPLEX_UNIT_SP, size.titleSp,
    )
    views.setTextViewTextSize(
        R.id.widget_lyric, TypedValue.COMPLEX_UNIT_SP, size.lyricSp,
    )

    val primary = if (size.darkMode) TEXT_PRIMARY_DARK else TEXT_PRIMARY_LIGHT
    val secondary = if (size.darkMode) TEXT_SECONDARY_DARK else TEXT_SECONDARY_LIGHT
    val lyricColour = if (size.darkMode) TEXT_LYRIC_DARK else TEXT_LYRIC_LIGHT
    val glyphTint = if (size.darkMode) 0 else TEXT_PRIMARY_LIGHT

    views.setTextViewText(
        R.id.widget_title,
        if (snapshot.hasTrack) {
            snapshot.title
        } else {
            context.getString(R.string.widget_nothing_played)
        },
    )
    views.setTextColor(R.id.widget_title, primary)
    views.setViewVisibility(
        R.id.widget_title,
        if (size.showTitle) View.VISIBLE else View.GONE,
    )
    val prevNextVisibility =
        if (size.showPrevNext) View.VISIBLE else View.GONE
    views.setViewVisibility(R.id.widget_previous, prevNextVisibility)
    views.setViewVisibility(R.id.widget_next, prevNextVisibility)

    if (size.layout != R.layout.widget_media_compact) {
        views.setTextViewText(R.id.widget_artist, snapshot.artist)
        views.setTextColor(R.id.widget_artist, secondary)
        views.setViewVisibility(
            R.id.widget_artist,
            if (snapshot.artist.isBlank() || !size.showArtist) {
                View.GONE
            } else {
                View.VISIBLE
            },
        )
    }

    val lyricText = when {
        !size.showLyric -> ""
        config.style == WidgetStyle.POSTER -> ""
        config.showLyrics && snapshot.lyricLine.isNotBlank() -> "♪ ${snapshot.lyricLine}"
        size.layout == R.layout.widget_media_compact -> snapshot.artist
        else -> ""
    }
    views.setTextViewText(R.id.widget_lyric, lyricText)
    views.setTextColor(R.id.widget_lyric, lyricColour)
    views.setViewVisibility(
        R.id.widget_lyric,
        if (lyricText.isBlank()) View.GONE else View.VISIBLE,
    )

    val now = SystemClock.elapsedRealtime()
    views.setImageViewBitmap(
        R.id.widget_progress,
        MediaWidgetSeek.bitmap(
            snapshot.progressAt(now).toFloat() / MediaWidgetSnapshot.PROGRESS_MAX,
            size.darkMode,
        ),
    )
    MediaWidgetSeek.zoneIds.forEachIndexed { zone, zoneId ->
        views.setOnClickPendingIntent(
            zoneId,
            MediaWidgetActions.seekPendingIntent(
                context, MediaWidgetSeek.fractionFor(zone),
            ),
        )
    }
    views.setViewVisibility(
        R.id.widget_seek,
        if (snapshot.hasTrack && snapshot.durationMs > 0L &&
            config.style != WidgetStyle.MINIMAL
        ) View.VISIBLE else View.INVISIBLE,
    )
    if (size.layout == R.layout.widget_media_large) {
        val timesVisibility = if (size.showTimes) View.VISIBLE else View.GONE
        views.setViewVisibility(R.id.widget_elapsed, timesVisibility)
        views.setViewVisibility(R.id.widget_duration, timesVisibility)
        views.setTextViewText(
            R.id.widget_elapsed,
            MediaWidgetSnapshot.formatTime(snapshot.positionAt(now)),
        )
        views.setTextViewText(
            R.id.widget_duration,
            if (snapshot.durationMs > 0L) {
                MediaWidgetSnapshot.formatTime(snapshot.durationMs)
            } else {
                ""
            },
        )
        views.setTextColor(R.id.widget_elapsed, secondary)
        views.setTextColor(R.id.widget_duration, secondary)
    }

    if (!partial || !MediaWidgetProgress.glyphMatches(id, snapshot.isPlaying)) {
        views.setImageViewResource(
            R.id.widget_toggle,
            MediaWidgetSnapshot.toggleIconRes(snapshot.isPlaying),
        )
        views.setContentDescription(
            R.id.widget_toggle,
            context.getString(MediaWidgetSnapshot.toggleLabelRes(snapshot.isPlaying)),
        )
    }
    for (button in glyphButtons(size.layout)) {
        views.setInt(button, "setColorFilter", glyphTint)
    }

    if (size.layout != R.layout.widget_media_compact) {
        views.setViewVisibility(
            R.id.widget_like,
            if (config.showLike && snapshot.canLike && size.showLikeButton &&
                config.style != WidgetStyle.POSTER && config.style != WidgetStyle.AMBIENT
            ) View.VISIBLE else View.GONE,
        )
        views.setImageViewResource(
            R.id.widget_like,
            if (snapshot.isLiked) R.drawable.ic_widget_star_filled else R.drawable.ic_widget_star,
        )
        views.setContentDescription(
            R.id.widget_like,
            context.getString(
                if (snapshot.isLiked) R.string.remove_from_liked else R.string.like,
            ),
        )
    }

    val ambientOn = config.showAmbient && size.showAmbientButton &&
        config.style != WidgetStyle.AMBIENT &&
        config.style != WidgetStyle.POSTER && AmbientPreferences.isEnabled(context)
    views.setViewVisibility(
        R.id.widget_ambient,
        if (ambientOn) View.VISIBLE else View.GONE,
    )
    if (ambientOn) {
        views.setOnClickPendingIntent(R.id.widget_ambient, openAmbient(context))
    }

    val floatingShown = size.showAmbientButton &&
        config.style != WidgetStyle.AMBIENT &&
        config.style != WidgetStyle.POSTER
    views.setViewVisibility(
        R.id.widget_floating,
        if (floatingShown) View.VISIBLE else View.GONE,
    )
    if (floatingShown) {
        views.setInt(
            R.id.widget_floating,
            "setBackgroundResource",
            if (FloatingLyricsPreferences.isEnabled(context)) {
                R.drawable.widget_toggle_on
            } else {
                R.drawable.widget_transport_button
            },
        )
        views.setOnClickPendingIntent(
            R.id.widget_floating,
            MediaWidgetActions.floatingPendingIntent(context),
        )
    }

    val shuffleOn = config.showShuffle && size.showShuffleButton &&
        config.style != WidgetStyle.POSTER && config.style != WidgetStyle.AMBIENT
    views.setViewVisibility(
        R.id.widget_shuffle,
        if (shuffleOn) View.VISIBLE else View.GONE,
    )
    if (shuffleOn) {
        views.setInt(
            R.id.widget_shuffle,
            "setBackgroundResource",
            if (snapshot.shuffleEnabled) R.drawable.widget_toggle_on else R.drawable.widget_transport_button,
        )
        views.setContentDescription(
            R.id.widget_shuffle,
            context.getString(if (snapshot.shuffleEnabled) R.string.shuffle_on else R.string.shuffle_off),
        )
    }

    val open = openPlayer(context)
    views.setOnClickPendingIntent(R.id.widget_root, open)

    if (snapshot.hasTrack) {
        views.setImageAlpha(R.id.widget_toggle, ALPHA_ENABLED)
        views.setImageAlpha(
            R.id.widget_previous,
            if (snapshot.hasPrevious) ALPHA_ENABLED else ALPHA_DISABLED,
        )
        views.setImageAlpha(
            R.id.widget_next,
            if (snapshot.hasNext) ALPHA_ENABLED else ALPHA_DISABLED,
        )
        views.setOnClickPendingIntent(
            R.id.widget_toggle,
            MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_TOGGLE),
        )
        views.setOnClickPendingIntent(
            R.id.widget_previous,
            MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_PREVIOUS),
        )
        views.setOnClickPendingIntent(
            R.id.widget_next,
            MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_NEXT),
        )
        if (size.layout != R.layout.widget_media_compact) {
            views.setImageAlpha(R.id.widget_like, ALPHA_ENABLED)
            views.setOnClickPendingIntent(
                R.id.widget_like,
                MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_LIKE),
            )
        }
        if (shuffleOn) {
            views.setImageAlpha(R.id.widget_shuffle, ALPHA_ENABLED)
            views.setOnClickPendingIntent(
                R.id.widget_shuffle,
                MediaWidgetActions.pendingIntent(context, MediaWidgetActions.ACTION_SHUFFLE),
            )
        }
    } else {
        for (button in transportButtons(size.layout)) {
            views.setImageAlpha(button, ALPHA_DISABLED)
            views.setOnClickPendingIntent(button, open)
        }
        if (shuffleOn) {
            views.setImageAlpha(R.id.widget_shuffle, ALPHA_DISABLED)
            views.setOnClickPendingIntent(R.id.widget_shuffle, open)
        }
    }
    return views
}
