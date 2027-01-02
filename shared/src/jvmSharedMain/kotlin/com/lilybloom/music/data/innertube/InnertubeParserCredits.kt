package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.model.ArtistNameIndex
import com.lilybloom.music.data.model.ArtistRef
import com.lilybloom.music.data.model.Song
import kotlinx.serialization.json.JsonElement
import java.util.Locale

/** The artist / album pages a run list links out to, and their names. */
internal data class Credits(
    val artistId: String? = null,
    val artistName: String? = null,
    /** Every credited artist, not just the lead — see [Song.artists]. */
    val artists: List<ArtistRef> = emptyList(),
    val albumId: String? = null,
    val albumName: String? = null,
)

/** The artist and album a run list links out to, and every credited artist. */
internal fun creditsOf(runs: List<JsonElement>): Credits {
    var credits = Credits()
    val artists = mutableListOf<ArtistRef>()
    runs.forEach { run ->
        val browse = run.o("navigationEndpoint").o("browseEndpoint")
        val id = browse.s("browseId") ?: return@forEach
        val pageType = browse.o("browseEndpointContextSupportedConfigs")
            .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()
        if ("ARTIST" !in pageType && "ALBUM" !in pageType) return@forEach
        val name = run.s("text").orEmpty()
        if ("ARTIST" in pageType) {
            if (name.isNotBlank()) {
                artists += ArtistRef(name = name, browseId = id)
            }
            if (credits.artistId == null) {
                credits = credits.copy(artistId = id, artistName = name)
            }
        } else if (credits.albumId == null) {
            credits = credits.copy(albumId = id, albumName = name)
        }
    }
    ArtistNameIndex.record(artists)
    return if (artists.isEmpty()) credits else credits.copy(artists = artists)
}

/** Every name in the artist segment, including names without a browse link. */
internal fun artistNamesFromRuns(runs: List<JsonElement>): String? {
    val groups = mutableListOf<MutableList<JsonElement>>(mutableListOf())
    runs.forEach { run ->
        if (run.s("text")?.trim() == "•") {
            groups += mutableListOf<JsonElement>()
        } else {
            groups.last() += run
        }
    }
    val artistGroup = groups.firstOrNull { group ->
        group.any { run ->
            val pageType = run.o("navigationEndpoint").o("browseEndpoint")
                .o("browseEndpointContextSupportedConfigs")
                .o("browseEndpointContextMusicConfig").s("pageType").orEmpty()
            "ARTIST" in pageType
        }
    } ?: return null
    return artistGroup.mapIndexedNotNull { index, run ->
        if (index % 2 != 0) return@mapIndexedNotNull null
        run.s("text")?.trim()?.takeIf { it.isNotBlank() }
    }.distinct().joinToString(", ").ifBlank { null }
}

/** Who a release page is billed to, off its own header. */
internal fun pageCredit(root: JsonElement): Credits {
    val header = HEADER_RENDERERS.firstNotNullOfOrNull {
        collectRenderers(root, it).firstOrNull()
    } ?: return Credits()
    val lines = HEADER_CREDIT_LINES.map { header.o(it).a("runs").orEmpty() }
    val parts = lines.flatMap { line ->
        line.joinToString("") { it.s("text").orEmpty() }.split(" • ", " · ").map(String::trim)
    }
    if (parts.none { it.lowercase(Locale.ROOT) in RELEASE_WORDS }) return Credits()

    val credits = creditsOf(lines.flatten())
    val creditedArtists = lines.firstNotNullOfOrNull(::artistNamesFromRuns)
    if (creditedArtists != null) return credits.copy(artistName = creditedArtists)
    val name = parts.firstOrNull {
        it.isNotBlank() && it.lowercase(Locale.ROOT) !in TYPE_WORDS && !it.matches(TALLY) &&
            !it.matches(YEAR) && !it.matches(DURATION)
    }
    return credits.copy(artistName = name)
}
