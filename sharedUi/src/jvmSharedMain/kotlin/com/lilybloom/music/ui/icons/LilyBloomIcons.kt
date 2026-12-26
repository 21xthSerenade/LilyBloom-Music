package com.lilybloom.music.ui.icons

import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.PathParser
import androidx.compose.ui.graphics.vector.addPathNodes
import androidx.compose.ui.graphics.vector.group
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.unit.dp

/** Thick-stroke, round-capped icons in the spirit of Telegram's modern icon set. */
object LilyBloomIcons {

    internal const val STROKE = 2.2f

    internal val stroke = SolidColor(Color.Black)

    /** Compact list and quotation-bubble shapes used by the player controls. */
    val Queue: ImageVector get() = LilyBloomPlaybackIcons.Queue

    val LyricsQuote: ImageVector get() = LilyBloomMusicIcons.LyricsQuote

    /** Bluetooth audio output with the two radio arcs either side. */
    val BluetoothBroadcast: ImageVector get() = LilyBloomMusicIcons.BluetoothBroadcast

    val Play: ImageVector get() = LilyBloomPlaybackIcons.Play

    /** The one solid icon in the set, and the tab bar is why. */
    val Home: ImageVector get() = LilyBloomNavigationIcons.Home

    /** The phone tab bar's Explore, Library and Search glyphs. */
    val TabExplore: ImageVector get() = LilyBloomNavigationIcons.TabExplore

    /** Two units lower than the font sets it: the back card's top edge rises just past the em. */
    val TabLibrary: ImageVector get() = LilyBloomNavigationIcons.TabLibrary

    val TabSearch: ImageVector get() = LilyBloomNavigationIcons.TabSearch

    val TabRadio: ImageVector get() = LilyBloomNavigationIcons.TabRadio

    val Search: ImageVector get() = LilyBloomNavigationIcons.Search

    val Explore: ImageVector get() = LilyBloomNavigationIcons.Explore

    val Shuffle: ImageVector get() = LilyBloomPlaybackIcons.Shuffle

    val Repeat: ImageVector get() = LilyBloomPlaybackIcons.Repeat

    internal val QueueRepeat: ImageVector get() = LilyBloomPlaybackIcons.QueueRepeat

    internal val QueueRepeatOne: ImageVector get() = LilyBloomPlaybackIcons.QueueRepeatOne

    /** AutoPlay's lemniscate. */
    val Infinity: ImageVector get() = LilyBloomPlaybackIcons.Infinity

    /** Outlined disc behind a solid disc with a center hole, for the queue's AutoMix control. */
    internal val QueueAutoMix: ImageVector get() = LilyBloomPlaybackIcons.QueueAutoMix

    /** Beamed pair of notes, for instrumental stretches in the lyrics. */
    val MusicNote: ImageVector get() = LilyBloomMusicIcons.MusicNote

    /** Two beamed notes, filled, sitting level — what the lyrics show through an instrumental. */
    val Instrumental: ImageVector get() = LilyBloomMusicIcons.Instrumental

    /** Speech bubble with two lines of words. */
    val Lyrics: ImageVector get() = LilyBloomMusicIcons.Lyrics

    /** Plain chevron — a disclosure hint, not a directional arrow. */
    val ChevronRight: ImageVector get() = LilyBloomNavigationIcons.ChevronRight

    /** The player's like control, in two weights. */
    val Heart: ImageVector get() = LilyBloomActionIcons.Heart

    val HeartFilled: ImageVector get() = LilyBloomActionIcons.HeartFilled

    /** Favorite, the way Apple Music draws it: a five-point star whose tips are softened by. */
    val Star: ImageVector get() = LilyBloomActionIcons.Star

    val StarFilled: ImageVector get() = LilyBloomActionIcons.StarFilled

    /** Adding something — a new playlist, on the library shelf. */
    val Plus: ImageVector get() = LilyBloomActionIcons.Plus

    /** A tick — the other half of [Plus]. */
    val Check: ImageVector get() = LilyBloomActionIcons.Check

    /** Arrow pointing down into a tray — offline download. */
    val Download: ImageVector get() = LilyBloomActionIcons.Download

    /** Clock face with two hands — a download asked for but not yet on disk. */
    val Clock: ImageVector get() = LilyBloomActionIcons.Clock

    /** A pushpin, not a map marker: a round head with a straight needle kicked out to one. */
    val Pin: ImageVector get() = LilyBloomActionIcons.Pin

    /** Speed gauge used by high-performance display settings. */
    val Performance: ImageVector get() = LilyBloomActionIcons.Performance

    /** Four frame-time bars, used by refresh-rate selection. */
    val FrameRate: ImageVector get() = LilyBloomActionIcons.FrameRate

    val Library: ImageVector get() = LilyBloomNavigationIcons.Library

    /** 2x2 grid icon (4 rounded squares) for switching layout to grid view. */
    val GridView: ImageVector get() = LilyBloomNavigationIcons.GridView

    /** List view icon (horizontal rows) for switching layout to list view. */
    val ListView: ImageVector get() = LilyBloomNavigationIcons.ListView

    /** AirPlay: three open rings over a solid triangle. */
    val AirPlay: ImageVector get() = LilyBloomPlaybackIcons.AirPlay

}
