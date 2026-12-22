package com.lilybloom.music.ui.player

import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.drawscope.DrawScope

/** Milliseconds on the clock `SystemClock.uptimeMillis` reads on the phone. */
internal expect fun uptimeMillis(): Long

/** Whether `Modifier.blur` actually blurs here, rather than being a no-op. */
internal expect val renderEffectBlurSupported: Boolean

/** The playback-synced marquee is only used in the Android player strip. */
internal expect val supportsLyricStripMarquee: Boolean

/** Holds off the display's idle timeout for as long as [enabled]. */
@Composable
internal expect fun KeepScreenOn(enabled: Boolean)

/** The app's language, as a BCP 47 tag. */
@Composable
internal expect fun appLanguageTag(): String

/** Back, for one of the player's own layers. Call order is priority order: a later call is the one
 * back reaches first while both are enabled. On the desktop, back is Escape. */
@Composable
expect fun PlayerBackHandler(enabled: Boolean, onBack: () -> Unit)

/** Whether a scroll that runs out inside a [PlayerDrawer] should drag the drawer with it. True only
 * where scrolling *is* dragging. */
internal expect val drawerFollowsListScroll: Boolean

/** Draws [block] clipped to the rectangle given, moved down by [dy] pixels. On the phone this is a
 * plain clip and translate. */
internal expect fun DrawScope.clipShiftedDown(
    left: Float,
    top: Float,
    right: Float,
    bottom: Float,
    dy: Float,
    block: DrawScope.() -> Unit,
)
