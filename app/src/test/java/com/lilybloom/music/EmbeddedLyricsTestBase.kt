package com.lilybloom.music

import com.lilybloom.music.data.lyrics.EmbeddedLyrics
import com.lilybloom.music.data.lyrics.LrcLib
import com.lilybloom.music.data.lyrics.LyricLine
import com.lilybloom.music.data.lyrics.LyricWord
import com.lilybloom.music.data.lyrics.toEnhancedLrc
import com.lilybloom.music.data.lyrics.toLrc
import com.lilybloom.music.download.FlacTagger
import com.lilybloom.music.download.Mp4Tagger
import com.lilybloom.music.download.WebmTagger
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File
import kotlin.io.path.createTempDirectory

/** Shared lyric fixture for the embedded-lyrics tests split out of EmbeddedLyricsTest. */
abstract class EmbeddedLyricsTestBase {

    internal val lrc = "[00:01.00]first line\n[00:05.00]second line"

}
