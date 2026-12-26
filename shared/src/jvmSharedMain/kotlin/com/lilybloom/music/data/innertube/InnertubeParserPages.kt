package com.lilybloom.music.data.innertube

import com.lilybloom.music.data.model.ArtistPage
import com.lilybloom.music.data.model.HomeShelf
import com.lilybloom.music.data.model.MoodGenre
import com.lilybloom.music.data.model.MoodGenreSection
import com.lilybloom.music.data.model.shelfLayoutFor
import com.lilybloom.music.data.model.Song
import kotlinx.serialization.json.JsonObject

/** The Moods & genres browse page is a set of navigation-button grids. */
internal fun InnertubeParser.parseMoodAndGenresImpl(response: JsonObject): List<MoodGenreSection> {
    val sections = response.o("contents")
        .o("singleColumnBrowseResultsRenderer").a("tabs")?.firstOrNull()
        .o("tabRenderer").o("content").o("sectionListRenderer").a("contents")
        .orEmpty()
    val parsed = sections.mapNotNull { section ->
        val grid = section.o("gridRenderer") ?: return@mapNotNull null
        val title = grid.o("header").o("gridHeaderRenderer").o("title").runs()
        val items = grid.a("items").orEmpty().mapNotNull { item ->
            val button = item.o("musicNavigationButtonRenderer") ?: return@mapNotNull null
            val endpoint = button.o("clickCommand").o("browseEndpoint")
                ?: button.o("navigationEndpoint").o("browseEndpoint")
                ?: return@mapNotNull null
            val browseId = endpoint.s("browseId") ?: return@mapNotNull null
            val label = button.o("buttonText").runs().takeIf { it.isNotBlank() }
                ?: return@mapNotNull null
            MoodGenre(
                title = label,
                browseId = browseId,
                params = endpoint.s("params"),
                stripeColor = button.o("solid").s("leftStripeColor")?.toLongOrNull(),
            )
        }
        if (title.isBlank() || items.isEmpty()) null else MoodGenreSection(title, items)
    }
    return parsed.filterIndexed { index, section ->
        val later = parsed.drop(index + 1)
            .flatMapTo(HashSet()) { it.items.map { item -> item.browseId to item.params } }
        val shortcuts = section.items.any { (it.browseId to it.params) in later }
        !shortcuts && !section.title.equals("For you", ignoreCase = true)
    }
}

/** Artist landing page: a "Top songs" shelf (only ~5 rows. */
internal fun InnertubeParser.parseArtistPageImpl(response: JsonObject): ArtistPage {
    val sections = response.o("contents")
        .o("singleColumnBrowseResultsRenderer").a("tabs")?.firstOrNull()
        .o("tabRenderer").o("content").o("sectionListRenderer").a("contents")
        .orEmpty()

    val songs = mutableListOf<Song>()
    var moreSongs: String? = null
    val shelves = mutableListOf<HomeShelf>()
    val header = response["header"]
    val credit = Credits(artistName = artistName(header))

    sections.forEach { section ->
        section.o("musicShelfRenderer")?.let { shelf ->
            shelf.a("contents").orEmpty().forEach { row ->
                parseResponsiveListItem(row.o("musicResponsiveListItemRenderer"), credit)
                    ?.let(songs::add)
            }
            if (moreSongs == null) {
                moreSongs = shelf.o("title").a("runs")?.firstOrNull()
                    .o("navigationEndpoint").o("browseEndpoint").s("browseId")
            }
        }
        section.o("musicCarouselShelfRenderer")?.let { carousel ->
            val header = carousel.o("header").o("musicCarouselShelfBasicHeaderRenderer")
            val title = header.o("title").runs()
            val items = carousel.a("contents").orEmpty().mapNotNull {
                parseTwoRowItem(it.o("musicTwoRowItemRenderer"))
            }.filter { it.browseId != null || it.isVideo }
            val moreEndpoint = header.o("title").a("runs")?.firstNotNullOfOrNull {
                it.o("navigationEndpoint").o("browseEndpoint")
            }
                ?: header.o("moreContentButton").o("buttonRenderer")
                    .o("navigationEndpoint").o("browseEndpoint")
                ?: header.o("moreContentButton").o("musicMoreContentButtonRenderer")
                    .o("navigationEndpoint").o("browseEndpoint")
                ?: header.a("endIcons")?.firstNotNullOfOrNull {
                    it.o("musicNavigationButtonRenderer").o("clickCommand").o("browseEndpoint")
                        ?: it.o("musicNavigationButtonRenderer").o("navigationEndpoint").o("browseEndpoint")
                }
                ?: header.o("navigationEndpoint").o("browseEndpoint")
            val moreBrowseId = moreEndpoint.s("browseId")
            val moreParams = moreEndpoint.s("params")
            if (title.isNotBlank() && items.isNotEmpty()) {
                shelves += HomeShelf(
                    title = title,
                    items = items,
                    moreBrowseId = moreBrowseId,
                    moreParams = moreParams,
                    layout = shelfLayoutFor(title, items, fromList = false),
                )
            }
        }
    }
    return ArtistPage(
        songs, moreSongs, shelves,
        thumbnailUrl = artistThumbnail(header),
        name = credit.artistName,
        description = parseDescription(response),
        subscriberCountText = subscriberCount(header),
        monthlyListenerCount = monthlyListeners(header),
        subscription = subscription(header),
        radio = headerWatchTarget(header, "startRadioButton"),
        shuffle = headerWatchTarget(header, "playButton"),
    )
}
