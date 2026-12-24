package com.couchfi.player.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveClockTest {

    private val clock = LiveClock().apply { tunedIn(1_000_000L) }
    private fun at(seconds: Int) = 1_000_000L + seconds * 1_000L

    @Test fun staysAtNowWhilePlaying() {
        assertEquals(0L, clock.delay(at(60)))
        assertEquals(0L to 60_000L, clock.window(60_000L, at(60)))
    }

    @Test fun rewindingAndPausingAddDelay() {
        assertEquals(50_000L, clock.seek(60_000L, 50_000L, 0L, 65_000L, at(60)))
        assertEquals(10_000L, clock.delay(at(90)))
        clock.pause(at(90))
        assertEquals(30_000L, clock.delay(at(110)))
        clock.resume(at(110))
        assertEquals(30_000L, clock.delay(at(200)))
    }

    @Test fun forwardStopsAtNow() {
        clock.seek(60_000L, 40_000L, 0L, 65_000L, at(60))
        // More is buffered than "now", but playback doesn't go past now.
        assertEquals(60_000L, clock.seek(40_000L, 99_000L, 0L, 65_000L, at(60)))
        assertEquals(0L, clock.delay(at(60)))
        assertNull(clock.seek(60_000L, 70_000L, 0L, 65_000L, at(60)))
    }

    @Test fun forwardNearNowGoesFullyLive() {
        clock.seek(60_000L, 20_000L, 0L, 65_000L, at(60))
        // 8 s short of now, and the newest audio is 3 s short of now.
        assertEquals(57_000L, clock.seek(20_000L, 52_000L, 0L, 57_000L, at(60)))
        assertEquals(0L, clock.delay(at(60)))
    }

    @Test fun aShortRewindFromLiveDoesNotSnapBack() {
        assertEquals(55_000L, clock.seek(60_000L, 55_000L, 0L, 65_000L, at(60)))
        assertEquals(5_000L, clock.delay(at(60)))
    }

    @Test fun rewindStopsAtTheOldestAudio() {
        assertEquals(20_000L, clock.seek(60_000L, 0L, 20_000L, 65_000L, at(60)))
        assertEquals(40_000L, clock.delay(at(60)))
    }
}
