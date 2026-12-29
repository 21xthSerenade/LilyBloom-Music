package com.lilybloom.music.ui.navigation

import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.Song
import com.lilybloom.music.ui.screens.SettingsCategory
import com.lilybloom.music.ui.screens.SettingsChoiceKind

/** A page pushed over the tabs: Settings and every page under it. */
sealed interface AppRoute {
    data object Settings : AppRoute
    data object AccountScrobbling : AppRoute
    data object Sources : AppRoute
    data object ListenTogether : AppRoute

    data object WearOs : AppRoute
    data object Equalizer : AppRoute
    data object Replay : AppRoute

    /** The song poster editor, seeded with the playing song when opened from the player. */
    data class Poster(val seed: Song? = null, val seeds: List<Song> = emptyList()) : AppRoute

    /** The lyric video studio for one song, opened as its own full-screen page like the poster. */
    data class LyricVideo(
        val song: Song,
        val durationMs: Long,
        val positionMs: Long,
    ) : AppRoute
    /** Guess the Song, optionally opened from a duel invite. */
    data class SongGuess(
        val inviteCode: String? = null,
        val inviteServer: String? = null,
    ) : AppRoute
    data object History : AppRoute
    data object Discord : AppRoute
    data object Spotify : AppRoute
    data object Downloads : AppRoute

    /** Settings → Backup and Restore → Google Drive backup. */
    data object DriveBackup : AppRoute

    /** Google Drive backup → which device this phone backs up or restores as. */
    data object DriveDevices : AppRoute

    /** A Library shelf's "Show all" — its own cards laid out again as a grid. */
    data class LibraryShowAll(val shelf: HomeShelf) : AppRoute

    /** An artist page's "Show all" for one shelf. */
    data class ArtistShelf(val browseId: String, val shelf: HomeShelf) : AppRoute

    /** Find Your Mood's Show all: every mood and activity, as a grid. */
    data object Moods : AppRoute

    /** One category of Settings, opened from its row on the main Settings page. */
    data class SettingsSection(val category: SettingsCategory) : AppRoute

    /** A Settings choice with more options than its row can show, as a page. */
    data class SettingsChoice(val choice: SettingsChoiceKind) : AppRoute

    /** The Equalizer's list of preset curves. */
    data object EqualizerPresets : AppRoute
}

/** Serializable form of a route, or null when it holds runtime objects. */
fun AppRoute.encodeSaved(): String? = when (this) {
    AppRoute.Settings -> "Settings"
    AppRoute.AccountScrobbling -> "AccountScrobbling"
    AppRoute.Sources -> "Sources"
    AppRoute.ListenTogether -> "ListenTogether"
    AppRoute.WearOs -> "WearOs"
    AppRoute.Equalizer -> "Equalizer"
    AppRoute.Replay -> "Replay"
    AppRoute.History -> "History"
    AppRoute.Discord -> "Discord"
    AppRoute.Spotify -> "Spotify"
    AppRoute.Downloads -> "Downloads"
    AppRoute.DriveBackup -> "DriveBackup"
    AppRoute.DriveDevices -> "DriveDevices"
    AppRoute.Moods -> "Moods"
    AppRoute.EqualizerPresets -> "EqualizerPresets"
    is AppRoute.SettingsSection -> "SettingsSection:" + category.name
    is AppRoute.SettingsChoice -> "SettingsChoice:" + choice.name
    // Song/shelf payloads are runtime data: never saved, parent restores.
    is AppRoute.Poster, is AppRoute.LyricVideo, is AppRoute.SongGuess,
    is AppRoute.LibraryShowAll, is AppRoute.ArtistShelf -> null
    else -> null
}

/** Decode one saved route; unknown or malformed values drop safely. */
fun decodeSavedRoute(value: String): AppRoute? {
    if (value.length > 64) return null
    return when {
        value.startsWith("SettingsSection:") ->
            SettingsCategory.entries
                .firstOrNull { it.name == value.removePrefix("SettingsSection:") }
                ?.let { AppRoute.SettingsSection(it) }
        value.startsWith("SettingsChoice:") ->
            SettingsChoiceKind.entries
                .firstOrNull { it.name == value.removePrefix("SettingsChoice:") }
                ?.let { AppRoute.SettingsChoice(it) }
        else -> when (value) {
            "Settings" -> AppRoute.Settings
            "AccountScrobbling" -> AppRoute.AccountScrobbling
            "Sources" -> AppRoute.Sources
            "ListenTogether" -> AppRoute.ListenTogether
            "WearOs" -> AppRoute.WearOs
            "Equalizer" -> AppRoute.Equalizer
            "Replay" -> AppRoute.Replay
            "History" -> AppRoute.History
            "Discord" -> AppRoute.Discord
            "Spotify" -> AppRoute.Spotify
            "Downloads" -> AppRoute.Downloads
            "DriveBackup" -> AppRoute.DriveBackup
            "DriveDevices" -> AppRoute.DriveDevices
            "Moods" -> AppRoute.Moods
            "EqualizerPresets" -> AppRoute.EqualizerPresets
            else -> null
        }
    }
}

/** Encode a whole stack for saved state, capped and payload-free. */
fun encodeSavedStack(routes: List<AppRoute>): ArrayList<String> =
    ArrayList(routes.mapNotNull { it.encodeSaved() }.takeLast(32))

fun decodeSavedStack(values: List<String>): List<AppRoute> =
    values.takeLast(32).mapNotNull { decodeSavedRoute(it) }
