package com.lilybloom.music

import com.lilybloom.music.ui.lyricvideo.LyricCodeLanguage
import com.lilybloom.music.ui.lyricvideo.codeIdentifier
import com.lilybloom.music.ui.lyricvideo.codePrefix
import com.lilybloom.music.ui.lyricvideo.codeSuffix
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The code staging writes twelve constructions per language. */
class CodeSyntaxVarietyTest {

    @Test fun twelveDistinctConstructionsPerLanguage() {
        for (language in LyricCodeLanguage.entries) {
            val shapes = (0 until 12).map { line ->
                codePrefix(language, line, "cause")
                    .joinToString(" ") { it.text } +
                    "|" + codeSuffix(language, line)
                    .joinToString(" ") { it.text }
            }
            assertEquals(
                "$language repeats a construction",
                12, shapes.toSet().size,
            )
        }
    }

    @Test fun identifiersBorrowTheLyric() {
        assertEquals("cause", codeIdentifier("Cause,", "verse01"))
        assertEquals("verse01", codeIdentifier("...", "verse01"))
        assertEquals("if_line", codeIdentifier("if", "verse01"))
        val rust = codePrefix(LyricCodeLanguage.RUST, 6, "cause")
            .joinToString(" ") { it.text }
        assertTrue(rust.contains("cause"))
    }
}
