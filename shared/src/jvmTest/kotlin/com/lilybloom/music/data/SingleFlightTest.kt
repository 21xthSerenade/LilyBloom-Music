package com.lilybloom.music.data

import java.util.concurrent.atomic.AtomicInteger
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFailsWith
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking

class SingleFlightTest {

    @Test
    fun concurrentCallersShareOneRun() = runBlocking {
        val flight = SingleFlight<String, Int>()
        val runs = AtomicInteger()
        val results = (1..8).map {
            async {
                flight.run("song") {
                    runs.incrementAndGet()
                    delay(50)
                    7
                }
            }
        }.awaitAll()
        assertEquals(List(8) { 7 }, results)
        assertEquals(1, runs.get())
    }

    @Test
    fun differentKeysRunSeparatelyAndFailureRetries() = runBlocking {
        val flight = SingleFlight<String, Int>()
        val runs = AtomicInteger()
        assertEquals(1, flight.run("a") { runs.incrementAndGet() })
        assertEquals(2, flight.run("b") { runs.incrementAndGet() })
        assertFailsWith<IllegalStateException> {
            flight.run("a") { error("miss") }
        }
        assertEquals(3, flight.run("a") { runs.incrementAndGet() + 2 })
    }
}
