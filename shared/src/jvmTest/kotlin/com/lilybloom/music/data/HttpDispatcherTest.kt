package com.lilybloom.music.data

import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFalse
import kotlin.test.assertTrue

class HttpDispatcherTest {

    @Test
    fun shuttingDownOneDispatcherLeavesTheOthersRunning() {
        val spotify = Http.isolatedDispatcher("spotify-test")
        val innertube = Http.isolatedDispatcher("innertube-test")
        try {
            // The teardown that used to kill search, Home and playback for
            // the rest of the process: one subsystem's executor shut down.
            spotify.executorService.shutdown()
            assertTrue(spotify.executorService.isShutdown)
            assertFalse(innertube.executorService.isShutdown)

            val ran = CountDownLatch(1)
            innertube.executorService.execute { ran.countDown() }
            assertTrue(ran.await(5, TimeUnit.SECONDS))
        } finally {
            innertube.executorService.shutdown()
        }
    }

    @Test
    fun isolatedDispatcherCarriesItsLimits() {
        val dispatcher = Http.isolatedDispatcher("limits-test", maxRequests = 32, maxRequestsPerHost = 8)
        try {
            assertEquals(32, dispatcher.maxRequests)
            assertEquals(8, dispatcher.maxRequestsPerHost)
        } finally {
            dispatcher.executorService.shutdown()
        }
    }

    @Test
    fun spotifyClientDoesNotShareTheSearchDispatcherOrPool() {
        assertFalse(Http.spotifyClient.dispatcher === Http.client.dispatcher)
        assertFalse(Http.spotifyClient.connectionPool === Http.client.connectionPool)
    }
}
