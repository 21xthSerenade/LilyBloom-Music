package com.lilybloom.music

import com.lilybloom.music.data.AppUpdateChecker
import org.junit.Assert.assertEquals
import org.junit.Test

class AppUpdateVersionTest {
    private fun check(latest: String, current: String, expected: Boolean) {
        assertEquals("$latest over $current", expected, AppUpdateChecker.isNewer(latest, current))
    }

    @Test fun pointBetaIsNewer() {
        check("1.11-beta14.1", "1.11-beta14", true)
        check("1.11-beta14.2", "1.11-beta14.1", true)
        check("1.11-beta14.2", "1.11-beta14", true)
        check("1.11-beta14.10", "1.11-beta14.2", true)
    }

    @Test fun olderOrEqualNeverOffered() {
        check("1.11-beta14", "1.11-beta14.1", false)
        check("1.11-beta14.1", "1.11-beta14.1", false)
        check("1.11-beta14.2", "1.11-beta14.2", false)
    }

    @Test fun publicPointReleaseIsNewer() {
        check("1.11.1", "1.11", true)
        check("1.11", "1.11.1", false)
        check("1.11.1", "1.11.1", false)
        check("1.11.2", "1.11.1", true)
        check("1.11.1", "1.11.2", false)
        check("1.11.2", "1.11.2", false)
    }

    @Test fun publicBeatsBeta() {
        check("1.11", "1.11-beta14.2", true)
        check("1.12", "1.11-beta14.2", true)
        check("1.11-beta14.2", "1.12", false)
        check("1.12", "1.12-beta1", true)
    }
}
