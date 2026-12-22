package com.lilybloom.music.data.model

import kotlinx.serialization.Serializable

/** One row of Home as the listener arranged it. */
@Serializable
data class HomeSectionPref(
    val key: String,
    val title: String,
    val visible: Boolean = true,
)

/** The listener's own order and visibility for Home's rows. */
@Serializable
data class HomeLayout(
    val sections: List<HomeSectionPref> = emptyList(),
) {
    val isDefault: Boolean get() = sections.isEmpty()

    fun isVisible(key: String): Boolean =
        sections.firstOrNull { it.key == key }?.visible ?: true

    companion object {
        val Default = HomeLayout()

        /** Home's Top Picks for You row. */
        const val TOP_PICKS = "top_picks"

        /** Find Your Mood, the lead row of moods. */
        const val FIND_YOUR_MOOD = "find_your_mood"

        /** The dedicated Recently played shelf, which has its own switch too. */
        const val RECENTS = "recents"

        private const val SHELF_PREFIX = "shelf:"

        /** The key a YouTube shelf is known by: its title, case-folded. */
        fun shelfKey(title: String): String = SHELF_PREFIX + title.trim().lowercase()

        fun isShelfKey(key: String): Boolean = key.startsWith(SHELF_PREFIX)

        /** The key for a shelf: [RECENTS] for the dedicated history row. */
        fun keyForShelf(title: String, recentTitle: String = "Recents"): String =
            if (title.trim().equals(recentTitle.trim(), ignoreCase = true)) RECENTS else shelfKey(title)
    }
}

/** The order [natural] should be drawn in under this layout. */
fun HomeLayout.arrange(natural: List<HomeSectionPref>): List<HomeSectionPref> {
    val rows = natural.distinctBy { it.key }
    if (sections.isEmpty()) return rows.filter { it.visible }
    val byKey = rows.associateBy { it.key }
    val arranged = sections.distinctBy { it.key }.mapNotNull { saved ->
        byKey[saved.key]?.let { naturalPref -> naturalPref.copy(visible = saved.visible) }
    }
    val arrangedKeys = arranged.mapTo(HashSet()) { it.key }
    val unseen = rows.filter { it.key !in arrangedKeys && it.visible }
    return arranged.filter { it.visible } + unseen
}

/** This layout merged with the [natural] rows the feed currently offers. */
fun HomeLayout.editableSections(natural: List<HomeSectionPref>): List<HomeSectionPref> {
    if (sections.isEmpty()) return natural.distinctBy { it.key }
    val byKey = natural.associateBy { it.key }
    val saved = sections.distinctBy { it.key }.map { pref ->
        byKey[pref.key]?.copy(visible = pref.visible) ?: pref
    }
    val savedKeys = saved.mapTo(HashSet()) { it.key }
    return saved + natural.filter { it.key !in savedKeys }
}
