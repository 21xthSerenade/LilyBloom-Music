package com.lilybloom.music

import com.lilybloom.music.data.model.TopPick
import com.lilybloom.music.data.model.TopPickKind
import com.lilybloom.music.ui.screens.topPicksContentKey
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Test

/** The shine epoch steps on a picks refresh, not on a new list of the same picks. */
class TopPicksContentKeyTest {

    private fun pick(title: String, browseId: String? = null) =
        TopPick(kind = TopPickKind.LATEST_RELEASE, title = title, browseId = browseId)

    @Test
    fun `same picks in a new list keep the key`() {
        assertEquals(
            topPicksContentKey(listOf(pick("A", "1"), pick("B", "2"))),
            topPicksContentKey(listOf(pick("A", "1"), pick("B", "2"))),
        )
    }

    @Test
    fun `a swapped card changes the key even at the same title`() {
        assertNotEquals(
            topPicksContentKey(listOf(pick("A", "1"))),
            topPicksContentKey(listOf(pick("A", "2"))),
        )
        assertNotEquals(
            topPicksContentKey(listOf(pick("A", "1"), pick("B", "2"))),
            topPicksContentKey(listOf(pick("B", "2"), pick("A", "1"))),
        )
    }
}
