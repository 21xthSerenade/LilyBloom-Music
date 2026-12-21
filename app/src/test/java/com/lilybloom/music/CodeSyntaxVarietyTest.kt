package com.lilybloom.music

import com.lilybloom.music.ui.lyricvideo.LyricCodeLanguage
import com.lilybloom.music.ui.lyricvideo.codeIdentifier
import com.lilybloom.music.ui.lyricvideo.codeIndentLevel
import com.lilybloom.music.ui.lyricvideo.codeOpeningTypingWindow
import com.lilybloom.music.ui.lyricvideo.codePrefix
import com.lilybloom.music.ui.lyricvideo.codeScaffoldAfter
import com.lilybloom.music.ui.lyricvideo.codeScaffoldBefore
import com.lilybloom.music.ui.lyricvideo.codeSuffix
import com.lilybloom.music.ui.lyricvideo.codeTypescriptName
import com.lilybloom.music.ui.lyricvideo.codeTypescriptWordText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The code staging writes a nested file in every language: a wrapping
 * function, an inner block, closers dedented level with their openers
 * and a blank row between functions.
 */
class CodeSyntaxVarietyTest {

    @Test fun everyLanguageNestsAndDedents() {
        for (language in LyricCodeLanguage.entries) {
            // Indent walks right into the inner block and back left.
            val indents = (0 until 6).map { codeIndentLevel(language, it) }
            assertEquals("$language indent", listOf(1, 1, 2, 2, 2, 1), indents)
            // Openers stand before the first and third lines only.
            assertEquals(1, codeScaffoldBefore(language, 0, "cause").size)
            assertEquals(0, codeScaffoldBefore(language, 1, "cause").size)
            assertEquals(1, codeScaffoldBefore(language, 2, "cause").size)
            assertEquals(0, codeScaffoldBefore(language, 3, "cause").size)
            assertEquals(
                "$language function opener indent",
                0, codeScaffoldBefore(language, 0, "cause").single().indent,
            )
            assertEquals(
                "$language inner opener indent",
                1, codeScaffoldBefore(language, 2, "cause").single().indent,
            )
            // Closers dedent level with their openers; a blank row
            // breathes between functions. Python closes by dedent.
            val innerClose = codeScaffoldAfter(language, 4, totalLines = 12)
            val functionClose = codeScaffoldAfter(language, 5, totalLines = 12)
            if (language == LyricCodeLanguage.PYTHON) {
                assertTrue(innerClose.isEmpty())
                assertTrue(functionClose.last().segments.isEmpty())
            } else {
                assertEquals(1, innerClose.single().indent)
                assertEquals("}", innerClose.single().segments.single().text)
                assertEquals(0, functionClose[functionClose.size - 2].indent)
                assertTrue(functionClose.last().segments.isEmpty())
            }
            // A song ending mid-function still closes what it opened.
            val tail = codeScaffoldAfter(language, 2, totalLines = 3)
            assertTrue("$language tail closes", tail.isNotEmpty())
        }
    }

    @Test fun statementShapesVaryInsideTheFunction() {
        for (language in LyricCodeLanguage.entries) {
            val shapes = (0 until 12).map { line ->
                codePrefix(language, line, "cause")
                    .joinToString(" ") { it.text } +
                    "|" + codeSuffix(language, line)
                    .joinToString(" ") { it.text }
            }
            assertTrue(
                "$language repeats one shape",
                shapes.toSet().size >= 6,
            )
        }
    }

    @Test fun typescriptWritesLyricsAsIdentifiers() {
        // No string anywhere: words chain as identifiers with dot,
        // call, assignment and comparison connectors, camelCase
        // joins, and the last word closes the statement.
        val words = listOf(
            "jika", "dia", "cintaimu", "melebihi", "cintaku", "padamu",
        )
        for (line in 0 until 12) {
            val text = words.mapIndexed { index, word ->
                codeTypescriptWordText(
                    word, index, last = index == words.lastIndex,
                    lineIndex = line,
                )
            }.joinToString("")
            assertTrue("$line quoted: $text", !text.contains('"'))
            assertTrue("$line unclosed: $text", text.endsWith(";"))
            assertEquals(
                "$line parens: $text",
                text.count { it == '(' }, text.count { it == ')' },
            )
        }
        assertEquals("jadikanAku", codeTypescriptName("jadikan aku", "verse01"))
        val opener = codeScaffoldBefore(
            LyricCodeLanguage.TYPESCRIPT, 0, "jadikan aku",
        ).single().segments.joinToString(" ") { it.text }
        assertTrue(opener.contains("jadikanAku"))
        assertTrue(opener.contains("export"))
    }

    @Test fun openerTypesAcrossAnEmptyIntroOnly() {
        // A two-second intro: the opener types across it and lands
        // flush on the first word.
        val intro = codeOpeningTypingWindow(
            segmentStartMs = 10_000L,
            firstLyricMs = 12_000L,
            openingChars = 45,
        )
        assertEquals(12_000L, intro?.second)
        assertEquals(10_000L, intro?.first)
        // A long intro does not type in slow motion: the pace caps
        // and the window starts later, still ending on the lyric.
        val longIntro = codeOpeningTypingWindow(
            segmentStartMs = 0L,
            firstLyricMs = 20_000L,
            openingChars = 45,
        )
        assertEquals(20_000L, longIntro?.second)
        assertEquals(20_000L - 45L * 60L, longIntro?.first)
        // No gap beyond the head pad: no window, the syntax stands
        // whole with the first word instead of making it late.
        assertEquals(
            null,
            codeOpeningTypingWindow(10_000L, 10_150L, openingChars = 45),
        )
        assertEquals(
            null,
            codeOpeningTypingWindow(10_000L, 10_000L, openingChars = 45),
        )
    }

    @Test fun identifiersBorrowTheLyric() {
        assertEquals("cause", codeIdentifier("Cause,", "verse01"))
        assertEquals("verse01", codeIdentifier("...", "verse01"))
        assertEquals("if_line", codeIdentifier("if", "verse01"))
        val rust = codePrefix(LyricCodeLanguage.RUST, 0, "cause")
            .joinToString(" ") { it.text }
        assertTrue(rust.contains("cause"))
    }
}
