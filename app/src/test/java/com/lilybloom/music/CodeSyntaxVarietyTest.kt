package com.lilybloom.music

import com.lilybloom.music.ui.lyricvideo.LyricCodeLanguage
import com.lilybloom.music.ui.lyricvideo.codeGhostHintAlpha
import com.lilybloom.music.ui.lyricvideo.codeGhostHintText
import com.lilybloom.music.ui.lyricvideo.codeIdentifier
import com.lilybloom.music.ui.lyricvideo.codeIndentLevel
import com.lilybloom.music.ui.lyricvideo.codeInstrumentalTypingWindow
import com.lilybloom.music.ui.lyricvideo.codeOpeningTypingWindow
import com.lilybloom.music.ui.lyricvideo.codePrefix
import com.lilybloom.music.ui.lyricvideo.codeScaffoldAfter
import com.lilybloom.music.ui.lyricvideo.codeScaffoldBefore
import com.lilybloom.music.ui.lyricvideo.codeSquiggleWordIndex
import com.lilybloom.music.ui.lyricvideo.codeSuffix
import com.lilybloom.music.ui.lyricvideo.codeTypescriptName
import com.lilybloom.music.ui.lyricvideo.codeTypescriptWordText
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/** The code staging writes a nested file in every language: a wrapping function. */
class CodeSyntaxVarietyTest {

    @Test fun everyLanguageNestsAndDedents() {
        for (language in LyricCodeLanguage.entries) {
            val indents = (0 until 6).map { codeIndentLevel(language, it) }
            assertEquals("$language indent", listOf(1, 1, 2, 2, 2, 1), indents)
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
            val innerClose = codeScaffoldAfter(language, 4, totalLines = 12)
            val functionClose = codeScaffoldAfter(language, 5, totalLines = 12)
            if (language in setOf(
                    LyricCodeLanguage.PYTHON, LyricCodeLanguage.SQL,
                    LyricCodeLanguage.YAML, LyricCodeLanguage.ASSEMBLY,
                    LyricCodeLanguage.HASKELL,
                )
            ) {
                // Indentation and query languages have no closer row.
                assertTrue(innerClose.isEmpty())
                assertTrue(functionClose.last().segments.isEmpty())
            } else {
                assertEquals(1, innerClose.single().indent)
                assertTrue(innerClose.single().segments.single().text.isNotBlank())
                assertEquals(0, functionClose[functionClose.size - 2].indent)
                assertTrue(functionClose.last().segments.isEmpty())
            }
            val tail = codeScaffoldAfter(language, 2, totalLines = 3)
            if (language !in setOf(
                    LyricCodeLanguage.SQL, LyricCodeLanguage.YAML,
                    LyricCodeLanguage.ASSEMBLY, LyricCodeLanguage.HASKELL,
                )
            ) {
                assertTrue("$language tail closes", tail.isNotEmpty())
            }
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

    @Test fun openerTypesAcrossTheWholeIntro() {
        val intro = codeOpeningTypingWindow(
            segmentStartMs = 10_000L,
            firstLyricMs = 12_000L,
            openingChars = 45,
        )
        assertEquals(10_000L, intro?.first)
        assertEquals(12_000L - 180L, intro?.second)
        val longIntro = codeOpeningTypingWindow(
            segmentStartMs = 0L,
            firstLyricMs = 20_000L,
            openingChars = 45,
        )
        assertEquals(0L, longIntro?.first)
        assertEquals(20_000L - 180L, longIntro?.second)
        assertEquals(
            null,
            codeOpeningTypingWindow(10_000L, 10_150L, openingChars = 45),
        )
        assertEquals(
            null,
            codeOpeningTypingWindow(10_000L, 10_000L, openingChars = 45),
        )
    }

    @Test fun instrumentalTypesFromLyricEndToJustBeforeNextLyric() {
        val window = codeInstrumentalTypingWindow(
            previousLyricEndMs = 6_000L,
            nextLyricStartMs = 14_000L,
            bridgeChars = 80,
        )
        assertEquals(6_000L, window?.first)
        assertEquals(14_000L - 180L, window?.second)
        assertEquals(
            null,
            codeInstrumentalTypingWindow(6_000L, 7_000L, bridgeChars = 80),
        )
        assertEquals(
            null,
            codeInstrumentalTypingWindow(6_000L, 14_000L, bridgeChars = 0),
        )
    }

    @Test fun thirtyLanguagesOnOffer() {
        assertEquals(30, LyricCodeLanguage.entries.size)
    }

    @Test fun scalaPerlAndJuliaWriteTheirOwnSyntax() {
        fun scaffold(language: LyricCodeLanguage, line: Int): String =
            codeScaffoldBefore(language, line, "cause").single()
                .segments.joinToString(" ") { it.text }
        fun statement(language: LyricCodeLanguage, line: Int): String =
            codePrefix(language, line, "cause")
                .joinToString(" ") { it.text } + " | " +
                codeSuffix(language, line).joinToString(" ") { it.text }

        assertTrue(scaffold(LyricCodeLanguage.SCALA, 0).contains("object"))
        assertTrue(scaffold(LyricCodeLanguage.SCALA, 0).contains("Lyrics"))
        assertTrue(scaffold(LyricCodeLanguage.SCALA, 2).contains("def"))
        assertTrue(statement(LyricCodeLanguage.SCALA, 0).contains("val"))
        assertTrue(statement(LyricCodeLanguage.SCALA, 2).contains("+="))
        assertEquals(
            "}",
            codeScaffoldAfter(LyricCodeLanguage.SCALA, 5, totalLines = 12)
                .first().segments.single().text,
        )

        assertTrue(scaffold(LyricCodeLanguage.PERL, 0).contains("use"))
        assertTrue(scaffold(LyricCodeLanguage.PERL, 0).contains("strict"))
        assertTrue(scaffold(LyricCodeLanguage.PERL, 0).contains("sub"))
        assertTrue(statement(LyricCodeLanguage.PERL, 0).contains("my"))
        assertTrue(statement(LyricCodeLanguage.PERL, 0).contains("$" + "cause"))
        assertTrue(statement(LyricCodeLanguage.PERL, 2).contains("push"))
        assertTrue(statement(LyricCodeLanguage.PERL, 2).contains("@verses"))
        assertEquals(
            "}",
            codeScaffoldAfter(LyricCodeLanguage.PERL, 5, totalLines = 12)
                .first().segments.single().text,
        )

        assertTrue(
            scaffold(LyricCodeLanguage.JULIA, 0).contains("function"),
        )
        assertTrue(scaffold(LyricCodeLanguage.JULIA, 2).contains("if"))
        assertTrue(statement(LyricCodeLanguage.JULIA, 2).contains("push!"))
        assertTrue(statement(LyricCodeLanguage.JULIA, 3).contains("::"))
        assertEquals(
            "end",
            codeScaffoldAfter(LyricCodeLanguage.JULIA, 5, totalLines = 12)
                .first().segments.single().text,
        )
        assertEquals(
            "end",
            codeScaffoldAfter(LyricCodeLanguage.JULIA, 4, totalLines = 12)
                .single().segments.single().text,
        )
    }

    @Test fun ghostHintSuggestsNextWordInTheLanguageComment() {
        assertEquals(
            "// next: cause",
            codeGhostHintText(LyricCodeLanguage.SCALA, "cause,"),
        )
        assertEquals(
            "# next: cause",
            codeGhostHintText(LyricCodeLanguage.PERL, "cause"),
        )
        assertEquals(
            "# next: cause",
            codeGhostHintText(LyricCodeLanguage.JULIA, "cause"),
        )
        assertEquals(
            "/* next: cause */",
            codeGhostHintText(LyricCodeLanguage.CSS, "cause"),
        )
        assertEquals(
            "<!-- next: cause -->",
            codeGhostHintText(LyricCodeLanguage.HTML, "cause"),
        )
        assertEquals(
            "// next",
            codeGhostHintText(LyricCodeLanguage.JAVASCRIPT, null),
        )
        for (language in LyricCodeLanguage.entries) {
            assertTrue(
                "$language ghost hint",
                codeGhostHintText(language, "cause").isNotBlank(),
            )
        }
    }

    @Test fun ghostHintWaitsForTheLineToFinishTyping() {
        assertEquals(0f, codeGhostHintAlpha(900f, 1_000L), 0.001f)
        assertEquals(0f, codeGhostHintAlpha(1_000f, 1_000L), 0.001f)
        assertTrue(codeGhostHintAlpha(1_125f, 1_000L) in 0.4f..0.6f)
        assertEquals(1f, codeGhostHintAlpha(2_000f, 1_000L), 0.001f)
        assertEquals(1f, codeGhostHintAlpha(null, 1_000L), 0.001f)
        assertEquals(0f, codeGhostHintAlpha(2_000f, null), 0.001f)
    }

    @Test fun squiggleFlagsTheLongestWord() {
        assertEquals(
            2,
            codeSquiggleWordIndex(
                listOf("\"if", "you", "remember", "me\""),
            ),
        )
        assertEquals(0, codeSquiggleWordIndex(listOf("cause", "again")))
        assertEquals(-1, codeSquiggleWordIndex(emptyList()))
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
