package com.lilybloom.music.ui.player

import kotlin.test.Test
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class LyricsTranslationStateHolderTest {

    @Test
    fun bindsToDocumentIdentityNotSurfaceVisit() {
        val holder = LyricsTranslationStateHolder()
        holder.bind("doc-a", "en")
        assertTrue(holder.isBoundTo("doc-a", "en"))
        // Bound identity is snapshot state readers can observe.
        assertTrue(holder.boundIdentity == "doc-a")
        assertTrue(holder.boundLanguage == "en")
        // Audio/Video swap: same document, no reset.
        holder.bind("doc-a", "en")
        assertTrue(holder.isBoundTo("doc-a", "en"))
        // Leaving for Glass Stage keeps the binding and ready state.
        holder.onSurfaceDisposed()
        assertTrue(holder.isBoundTo("doc-a", "en"))
        // A new document resets it.
        holder.bind("doc-b", "en")
        assertFalse(holder.isBoundTo("doc-a", "en"))
        assertTrue(holder.isBoundTo("doc-b", "en"))
    }
}
