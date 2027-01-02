package com.lilybloom.music.widget

import android.app.PendingIntent
import android.appwidget.AppWidgetManager
import android.content.Context
import android.content.Intent
import android.content.res.Configuration
import android.os.Bundle
import android.widget.RemoteViews
import com.lilybloom.music.MainActivity
import com.lilybloom.music.lockscreen.AmbientFullScreen
import com.lilybloom.music.playback.PlayerDeepLink
import kotlin.math.roundToInt

/** The capsule's size, as [MediaWidget.measure] reads it. */
internal fun MediaWidgetPill.Companion.measureImpl(
    context: Context,
    manager: AppWidgetManager,
    id: Int,
    optionsOverride: Bundle?,
): MediaWidgetPill.Companion.PillSize {
    val options = optionsOverride
        ?: runCatching { manager.getAppWidgetOptions(id) }.getOrNull()
    val landscape =
        context.resources.configuration.orientation == Configuration.ORIENTATION_LANDSCAPE
    val widthDp = options?.getInt(
        if (landscape) {
            AppWidgetManager.OPTION_APPWIDGET_MAX_WIDTH
        } else {
            AppWidgetManager.OPTION_APPWIDGET_MIN_WIDTH
        },
    )?.takeIf { it > 0 } ?: FALLBACK_WIDTH_DP
    val heightDp = options?.getInt(
        if (landscape) {
            AppWidgetManager.OPTION_APPWIDGET_MIN_HEIGHT
        } else {
            AppWidgetManager.OPTION_APPWIDGET_MAX_HEIGHT
        },
    )?.takeIf { it > 0 } ?: CAPSULE_DP
    val capsuleDp = heightDp.coerceIn(CAPSULE_MIN_DP, CAPSULE_HUGE_DP)
        .let { if (heightDp > CAPSULE_DP) it else minOf(CAPSULE_DP, it) }
    val artDp = (capsuleDp - ART_INSET_DP).coerceAtLeast(ART_MIN_DP)
    val buttonDp = when {
        widthDp < PREV_NEXT_MIN_WIDTH_DP -> BUTTON_TINY_DP
        widthDp < ART_MIN_WIDTH_DP -> BUTTON_NARROW_DP
        capsuleDp >= CAPSULE_HUGE_DP -> BUTTON_HUGE_DP
        capsuleDp < 64 || widthDp < 230 -> BUTTON_SMALL_DP
        else -> BUTTON_DP
    }
    return MediaWidgetPill.Companion.PillSize(
        widthPx = (widthDp * context.resources.displayMetrics.density)
            .roundToInt().coerceIn(1, MAX_WIDTH_PX),
        capsuleDp = capsuleDp,
        artDp = artDp,
        buttonDp = buttonDp,
        showTitle = capsuleDp >= TITLE_MIN_CAPSULE_DP &&
            widthDp >= TITLE_MIN_WIDTH_DP,
        showArt = widthDp >= ART_MIN_WIDTH_DP,
        showPrevNext = widthDp >= PREV_NEXT_MIN_WIDTH_DP,
        showLikeButton = widthDp >= LIKE_MIN_WIDTH_DP,
        showShuffleButton = widthDp >= SHUFFLE_MIN_WIDTH_DP,
        showAmbientButton = widthDp >= AMBIENT_MIN_WIDTH_DP,
    )
}

internal fun RemoteViews.setImageAlphaImpl(viewId: Int, alpha: Int) =
    setInt(viewId, "setImageAlpha", alpha)

/** Same intent as [MediaWidget]'s, and why it has no action is explained there. */
internal fun openPlayerImpl(context: Context): PendingIntent {
    val intent = Intent(context, MainActivity::class.java)
        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_SINGLE_TOP)
        .putExtra(PlayerDeepLink.EXTRA_OPEN_PLAYER, true)
    return PendingIntent.getActivity(
        context,
        MediaWidgetPill.REQUEST_OPEN_PLAYER,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

/** Opens the ambient always-on display. */
internal fun openAmbientImpl(context: Context): PendingIntent {
    val intent = AmbientFullScreen.activityIntent(context)
    return PendingIntent.getActivity(
        context,
        MediaWidgetPill.REQUEST_OPEN_AMBIENT,
        intent,
        PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
    )
}

internal fun AppWidgetManager.pushImpl(id: Int, views: RemoteViews) {
    runCatching { updateAppWidget(id, views) }
}

