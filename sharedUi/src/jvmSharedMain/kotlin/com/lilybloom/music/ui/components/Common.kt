package com.lilybloom.music.ui.components

import com.lilybloom.music.sharedui.resources.*
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The left and right inset every page's content sits at. */
val PAGE_GUTTER = 16.dp

/** Shared row/card shapes, built once rather than per recomposition. */
internal val RowArtShape = RoundedCornerShape(8.dp)
internal val PlayingBarsShape = RoundedCornerShape(6.dp)
internal val SignInBannerShape = RoundedCornerShape(22.dp)
internal val PillFieldShape = RoundedCornerShape(11.dp)

/** The inset the floating chrome sits at: the mini player. */
val BAR_GUTTER = PAGE_GUTTER

/** Where a divider under a track row starts: clear of the 52dp of artwork. */
val ROW_DIVIDER_INSET = PAGE_GUTTER + 68.dp

/** A numbered row's track-number column, the number centred in it: room for three digits. */
val TRACK_NUMBER_WIDTH = 24.dp

/** Where a divider under a numbered row starts: at its title, past the number. */
val NUMBERED_ROW_DIVIDER_INSET = PAGE_GUTTER + TRACK_NUMBER_WIDTH + PAGE_GUTTER

/** How wide the floating bars at the foot of the page. */
val FLOATING_BAR_MAX_WIDTH = 440.dp

/** Width of a card in the compact carousels — home shelves. */
val SHELF_CARD_WIDTH = 150.dp

/** A track's thumbnail box at [height]: square for a song. */
fun Modifier.trackArtSize(height: Dp, isVideo: Boolean): Modifier =
    if (isVideo && !VideoThumbnails.square) size(width = height * (16f / 9f), height = height) else size(height)

/** The "Square video thumbnails" setting, as every surface that sizes a music video reads. */
object VideoThumbnails {
    var square by mutableStateOf(false)
}

/** Share of the row a page of tracks takes, so the next page peeks in past it. */
private const val TRACK_COLUMN_FRACTION = 0.88f

/** How wide a sideways-paging column of track rows is ever allowed to get. */
private val TRACK_COLUMN_MAX_WIDTH = 400.dp

/** How wide a column of track rows should be in a row [available] wide. */
fun trackColumnWidth(available: Dp): Dp =
    minOf(available * TRACK_COLUMN_FRACTION, TRACK_COLUMN_MAX_WIDTH)
