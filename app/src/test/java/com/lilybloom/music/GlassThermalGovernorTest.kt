package com.lilybloom.music

import android.os.PowerManager
import com.lilybloom.music.ui.performance.GlassThermalLevel
import com.lilybloom.music.ui.performance.glassThermalStep
import com.lilybloom.music.ui.performance.glassThermalTarget
import org.junit.Assert.assertEquals
import org.junit.Test

class GlassThermalGovernorTest {

    @Test
    fun `status below moderate asks for cool`() {
        assertEquals(
            GlassThermalLevel.Cool,
            glassThermalTarget(PowerManager.THERMAL_STATUS_NONE),
        )
        assertEquals(
            GlassThermalLevel.Cool,
            glassThermalTarget(PowerManager.THERMAL_STATUS_LIGHT),
        )
    }

    @Test
    fun `moderate asks for warm and severe and beyond ask for hot`() {
        assertEquals(
            GlassThermalLevel.Warm,
            glassThermalTarget(PowerManager.THERMAL_STATUS_MODERATE),
        )
        assertEquals(
            GlassThermalLevel.Hot,
            glassThermalTarget(PowerManager.THERMAL_STATUS_SEVERE),
        )
        assertEquals(
            GlassThermalLevel.Hot,
            glassThermalTarget(PowerManager.THERMAL_STATUS_CRITICAL),
        )
        assertEquals(
            GlassThermalLevel.Hot,
            glassThermalTarget(PowerManager.THERMAL_STATUS_SHUTDOWN),
        )
    }

    @Test
    fun `escalation is immediate and may skip warm`() {
        assertEquals(
            GlassThermalLevel.Warm,
            glassThermalStep(GlassThermalLevel.Cool, GlassThermalLevel.Warm),
        )
        assertEquals(
            GlassThermalLevel.Hot,
            glassThermalStep(GlassThermalLevel.Cool, GlassThermalLevel.Hot),
        )
        assertEquals(
            GlassThermalLevel.Hot,
            glassThermalStep(GlassThermalLevel.Warm, GlassThermalLevel.Hot),
        )
    }

    @Test
    fun `de-escalation steps one level at a time`() {
        // Hot cooling straight to a light status still passes through Warm;
        // the governor's dwell re-check takes the second step.
        assertEquals(
            GlassThermalLevel.Warm,
            glassThermalStep(GlassThermalLevel.Hot, GlassThermalLevel.Cool),
        )
        assertEquals(
            GlassThermalLevel.Cool,
            glassThermalStep(GlassThermalLevel.Warm, GlassThermalLevel.Cool),
        )
    }

    @Test
    fun `holding a level is a no-op`() {
        for (level in GlassThermalLevel.entries) {
            assertEquals(level, glassThermalStep(level, level))
        }
    }
}
