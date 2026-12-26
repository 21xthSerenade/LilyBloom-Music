package com.lilybloom.music.ui.screens

import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.rounded.Add
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
import androidx.compose.ui.unit.dp
import com.lilybloom.music.data.DebugLog as Log
import com.lilybloom.music.ui.components.PAGE_GUTTER

internal const val MAX_ARTIST_SONGS = 20
internal const val SONGS_PER_COLUMN = 4
internal const val ARTIST_ROW_MAX_ITEMS = 5

/** The artist photo, very slightly taller than it is wide. */
internal const val ARTIST_PHOTO_RATIO = 0.95f

/** The framed sleeve on a release page, as a fraction of the page width. */
internal const val SLEEVE_FRACTION = 0.76f

/** ...and of its height, so a landscape window still shows the title under it. */
internal const val SLEEVE_MAX_HEIGHT = 0.5f

internal val SLEEVE_SHAPE = RoundedCornerShape(12.dp)
internal val SLEEVE_SHADOW = 18.dp

/** The tallest a full-bleed sleeve may be, as a fraction of the page's height. */
internal const val FULL_BLEED_MAX_HEIGHT = 0.62f

/** How much of a full-bleed sleeve's foot dissolves into the page. */
internal const val FULL_BLEED_FADE_FRACTION = 0.42f

/** How far the title rides up into that dissolve, where the sleeve has all but gone. */
internal val FULL_BLEED_TITLE_OVERLAP = 44.dp

/** Shuffle and Add to Library either side of the release page's Play pill. */
internal val RELEASE_SIDE_BUTTON = 50.dp
internal val RELEASE_ACTION_GAP = 14.dp

/** Past this the Play pill stops growing, so a tablet doesn't get a bar. */
internal val RELEASE_ACTIONS_MAX_WIDTH = 420.dp
internal val PILL_SHAPE = RoundedCornerShape(12.dp)

/** Where the search field sits once it is open. */
internal const val SEARCH_ITEM_INDEX = 1

/** The inset the header text and the action pills share. */
internal val HEADER_GUTTER = PAGE_GUTTER + 8.dp

/** Extra breathing room for the editorial copy on album and artist pages. */
internal val ABOUT_GUTTER = PAGE_GUTTER + 6.dp

/** The artist bio and everything below it: the page edge every page shares. */
internal val ARTIST_CONTENT_GUTTER = PAGE_GUTTER

/** How far past the foot of the artist photo the name is allowed to hang. */
internal val HEADER_DROP = 44.dp

/** How far the artist name/logo and everything under it sit above the usual [HEADER_DROP]. */
internal val ARTIST_HEADER_LIFT = 64.dp

/** The artist action row: a large Play flanked by two smaller glass circles. */
internal val ARTIST_PLAY_BUTTON = 70.dp

/** A larger share of a smaller circle than the release headers' 0.44. */
internal const val ARTIST_PLAY_ICON_SCALE = 0.56f
internal val ARTIST_SIDE_BUTTON = 52.dp
internal val ARTIST_ACTION_GAP = 24.dp

/** The title logo's widest share of the page, and tallest share of the photo. */
internal const val ARTIST_LOGO_WIDTH = 0.82f

/** The signature closing the About section. */
internal val ABOUT_LOGO_HEIGHT = 56.dp

/** A signature is drawn at this share of a title logo's size. */
internal const val SIGNATURE_SCALE = 0.7f
internal const val ARTIST_LOGO_MAX_HEIGHT = 0.30f

internal const val LOGO_RETRIES = 2
internal const val LOGO_RETRY_DELAY_MS = 800L

/** Vector signatures decode at this width so small files stay crisp laid out large. */
internal const val SVG_DECODE_WIDTH = 1600

private val CREDIT_SEPARATOR = Regex(""",\s|\s&\s|\s(?:x|and|feat\.?|ft\.?|with)\s""", RegexOption.IGNORE_CASE)

/** Whether this reads as several artists credited together rather than one name. */
internal fun String.looksLikeCredit() = CREDIT_SEPARATOR.containsMatchIn(this)

/** What a playlist's create shortcut is picking songs for. */
internal enum class PlaylistShortcutMode(val maxSongs: Int) {
    POSTER(5),
    LYRIC_VIDEO(1),
}

/** The playlist header's create shortcut and its picking state, as one value. */
internal data class PlaylistShortcutUi(
    val mode: PlaylistShortcutMode?,
    val selectedCount: Int,
    val canPoster: Boolean,
    val canLyricVideo: Boolean,
    /** Opens the create menu, hung off the shortcut circle that was tapped. */
    val onOpenMenu: () -> Unit,
    val onStart: (PlaylistShortcutMode) -> Unit,
    val onCancel: () -> Unit,
    val onConfirm: () -> Unit,
)
