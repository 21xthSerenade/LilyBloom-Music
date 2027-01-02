package com.lilybloom.music.data.model

/** The signed-in Google account, as YouTube Music reports it. */
data class Account(
    val name: String,
    val email: String,
    val thumbnailUrl: String?,
)

/** One identity the signed-in session can act as: the Google account's own channel. */
data class AccountChannel(
    val name: String,
    val subtitle: String,
    val thumbnailUrl: String?,
    val pageId: String?,
    val dataSyncId: String?,
    /** Whether YouTube's own switcher marks this as the session's active one. */
    val activeOnWeb: Boolean,
) {
    /** Identity of the selection, stable across refetches of the list. */
    val key: String get() = pageId ?: dataSyncId ?: name
}

data class HomeShelf(
    val title: String,
    val items: List<ShelfItem>,
    /** YouTube's "strapline" — the grey line Apple Music runs under a heading. */
    val subtitle: String = "",
    val moreBrowseId: String? = null,
    val moreParams: String? = null,
    val layout: ShelfLayout = ShelfLayout.CARDS,
)

/** These shelves without their music videos, and without any shelf that leaves empty. */
fun List<HomeShelf>.withoutVideos(): List<HomeShelf> = mapNotNull { shelf ->
    if (shelf.layout == ShelfLayout.VIDEO) return@mapNotNull null
    val items = shelf.items.filterNot { it.isVideo }
    if (items.isEmpty()) null else shelf.copy(items = items)
}

/** The layout a shelf of [items] gets, as the web player decides it. */
fun shelfLayoutFor(title: String, items: List<ShelfItem>, fromList: Boolean): ShelfLayout {
    if (items.isEmpty()) return ShelfLayout.CARDS
    val first = items.first()
    if (fromList && first.videoId != null) return ShelfLayout.LIST
    if (title.trim().equals("Listen again", ignoreCase = true)) return ShelfLayout.LIST
    if (items.count { it.isVideo } * 2 > items.size) return ShelfLayout.VIDEO
    return ShelfLayout.CARDS
}

/** These shelves minus any that mostly repeat one already on the page. */
fun List<HomeShelf>.withoutRepeatsOf(existing: List<HomeShelf>): List<HomeShelf> {
    val shown = existing.toMutableList()
    return filter { shelf ->
        val keys = shelf.browseKeys()
        val repeat = keys.isNotEmpty() && shown.any { other ->
            val shared = other.browseKeys().count { it in keys }
            shared > 0 && shared >= REPEAT_SHELF_SHARE * minOf(shelf.items.size, other.items.size)
        }
        if (!repeat) shown += shelf
        !repeat
    }
}

/** Share of the smaller shelf's items both must hold for one to count as a repeat of the. */
private const val REPEAT_SHELF_SHARE = 0.6

private fun HomeShelf.browseKeys(): Set<String> = items.mapNotNullTo(HashSet()) { it.browseId }

/** A page of the Home feed, plus the token for the next one — null once exhausted. */
data class HomeFeed(
    val shelves: List<HomeShelf>,
    val continuation: String?,
    /** The mood chips across the top of YouTube Music's Home; only the first page has them. */
    val chips: List<HomeChip> = emptyList(),
)

/** One of the chips across the top of YouTube Music's Home: Energize, Workout, Relax. */
data class HomeChip(
    val title: String,
    val params: String,
)

/** One server-defined group of the buttons shown on Explore. */
data class MoodGenreSection(
    val title: String,
    val items: List<MoodGenre>,
)

/** A mood or genre button and the exact browse request that it represents. */
data class MoodGenre(
    val title: String,
    val browseId: String,
    val params: String?,
    /** First real cover from the category's playlist shelves, loaded in the background. */
    val thumbnailUrl: String? = null,
    /** YouTube Music's own stripe colour for the button, as ARGB. */
    val stripeColor: Long? = null,
)
