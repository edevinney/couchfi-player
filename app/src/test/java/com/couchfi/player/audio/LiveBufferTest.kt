package com.couchfi.player.audio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class LiveBufferTest {

    private fun LiveBuffer.addSeconds(range: IntRange) =
        range.forEach { add(ByteArray(100), it * 1_000_000L) }

    @Test fun dropsFramesOlderThanTheWindow() {
        val b = LiveBuffer(maxDurationUs = 10_000_000L)
        b.addSeconds(0..25)
        assertEquals(15_000_000L, b.startUs)
        assertEquals(25_000_000L, b.endUs)
        assertEquals(15L, b.firstSeq)
        assertEquals(26L, b.nextSeq)
        assertNull(b.frame(14))
        assertEquals(15_000_000L, b.frame(15)?.timeUs)
    }

    @Test fun dropsFramesPastTheSizeLimit() {
        val b = LiveBuffer(maxBytes = 500)
        b.addSeconds(0..9)
        assertEquals(5L, b.firstSeq)
    }

    @Test fun findsTheFrameForATime() {
        val b = LiveBuffer(maxDurationUs = 10_000_000L)
        b.addSeconds(0..25)
        assertEquals(20L, b.seqAt(20_000_000L))
        assertEquals(21L, b.seqAt(20_500_000L))
        assertEquals(15L, b.seqAt(0L))
        assertEquals(26L, b.seqAt(99_000_000L))
    }

    @Test fun titlesFollowThePosition() {
        val b = LiveBuffer(maxDurationUs = 10_000_000L)
        b.addSeconds(0..5); b.addTitle("first")
        b.addSeconds(6..12); b.addTitle("second")
        assertEquals("", b.titleAt(2_000_000L))
        assertEquals("first", b.titleAt(8_000_000L))
        assertEquals("second", b.titleAt(12_000_000L))
        b.addSeconds(13..30)
        assertEquals("second", b.titleAt(b.startUs))
    }
}
