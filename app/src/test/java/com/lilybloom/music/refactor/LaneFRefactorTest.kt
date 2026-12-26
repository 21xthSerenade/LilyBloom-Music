package com.lilybloom.music.refactor

import androidx.compose.ui.geometry.Offset
import com.lilybloom.music.data.stats.ReplayPeriod
import com.lilybloom.music.data.stats.ReplaySummary
import com.lilybloom.music.ui.components.backdrop.backdropForceDue
import com.lilybloom.music.ui.components.calculateStageActivation
import com.lilybloom.music.ui.components.formatUsbCapability
import com.lilybloom.music.ui.replay.paletteOf
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDate
import java.time.YearMonth

/** Lane F split: declarations moved verbatim, so their behaviour must not drift. */
class LaneFRefactorTest {

    @Test
    fun `replay period ranges stay anchored to today`() {
        val today = LocalDate.of(2026, 12, 26)
        assertEquals(LocalDate.of(2026, 12, 21) to today, ReplayPeriod.THIS_WEEK.range(today))
        assertEquals(
            LocalDate.of(2026, 12, 1) to LocalDate.of(2026, 12, 31),
            ReplayPeriod.THIS_MONTH.range(today),
        )
        assertEquals(
            LocalDate.of(2026, 1, 1) to LocalDate.of(2026, 12, 31),
            ReplayPeriod.THIS_YEAR.range(today),
        )
        assertNull(ReplayPeriod.ALL_TIME.range(today))
        assertEquals("December 2026", ReplayPeriod.THIS_MONTH.label(today))
        assertTrue(ReplayPeriod.THIS_WEEK.needsDayFilter())
        assertFalse(ReplayPeriod.THIS_MONTH.needsDayFilter())
    }

    @Test
    fun `replay period coverage follows its range`() {
        val today = LocalDate.of(2026, 12, 26)
        assertTrue(ReplayPeriod.THIS_WEEK.covers(YearMonth.of(2026, 12), today))
        assertFalse(ReplayPeriod.THIS_WEEK.covers(YearMonth.of(2026, 11), today))
        assertTrue(ReplayPeriod.THIS_YEAR.covers(YearMonth.of(2026, 1), today))
        assertFalse(ReplayPeriod.THIS_YEAR.covers(YearMonth.of(2025, 12), today))
        assertTrue(ReplayPeriod.ALL_TIME.covers(YearMonth.of(2020, 1), today))
    }

    @Test
    fun `replay summary derives its totals and peak hour`() {
        val summary = ReplaySummary(
            period = ReplayPeriod.THIS_MONTH,
            label = "December 2026",
            totalMs = 7_200_000L,
            totalPlays = 30,
            songs = emptyList(),
            artists = emptyList(),
            albums = emptyList(),
            genres = emptyList(),
            hourOfDay = List(24) { if (it == 20) 5_000L else 0L },
            busiestDay = null,
            busiestDayMs = 0L,
            distinctSongs = 0,
            distinctArtists = 0,
            distinctAlbums = 0,
            since = null,
        )
        assertEquals(120L, summary.minutes)
        assertEquals(2L, summary.hours)
        assertEquals(20, summary.peakHour)
        assertTrue(summary.isEmpty)
    }

    @Test
    fun `usb capability text keeps its formatting`() {
        assertEquals("PCM 24-bit 48 kHz", formatUsbCapability("PCM24 48000 Hz"))
        assertEquals("PCM 16-bit 44.1 kHz", formatUsbCapability("PCM16 44100 Hz"))
        assertEquals("Float 32-bit 2.8224 MHz", formatUsbCapability("Float32 2822400 Hz"))
    }

    @Test
    fun `stage activation follows the travelling pulse`() {
        val centers = (0..4).associateWith { Offset(0f, it * 100f) }
        assertEquals(1f, calculateStageActivation(0, 0f, 1f, centers, 50f), 0f)
        assertEquals(0f, calculateStageActivation(4, 0f, 1f, centers, 50f), 0f)
        assertEquals(0.5f, calculateStageActivation(4, 0.9f, 1f, centers, 50f), 0.001f)
        assertEquals(0f, calculateStageActivation(4, 1f, 1f, centers, 50f), 0f)
        assertEquals(0f, calculateStageActivation(0, 0f, 0f, centers, 50f), 0f)
    }

    @Test
    fun `forced backdrop records still coalesce`() {
        assertTrue(backdropForceDue(elapsedMs = 0L, minIntervalMs = 32L, hasRecord = true, immediate = true))
        assertTrue(backdropForceDue(elapsedMs = 0L, minIntervalMs = 32L, hasRecord = false, immediate = false))
        assertTrue(backdropForceDue(elapsedMs = 32L, minIntervalMs = 32L, hasRecord = true, immediate = false))
        assertFalse(backdropForceDue(elapsedMs = 31L, minIntervalMs = 32L, hasRecord = true, immediate = false))
    }

    @Test
    fun `poster palette falls back without artwork`() {
        assertEquals(
            listOf(0xFF3A1C71.toInt(), 0xFFD76D77.toInt(), 0xFF2B5876.toInt(), 0xFFFFAF7B.toInt()),
            paletteOf(null),
        )
    }
}
