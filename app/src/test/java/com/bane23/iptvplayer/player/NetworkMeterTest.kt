package com.bane23.iptvplayer.player

import org.junit.Assert.assertEquals
import org.junit.Test

class NetworkMeterTest {
    @Test
    fun `network speed counts only while loading`() {
        val meter = NetworkMeter()
        // 250 000 bajtova u sekundi = 2000 kbit/s.
        meter.sample(bytes = 250_000, elapsedMs = 1_000, mediaMs = 500, loading = true)
        assertEquals(2_000, meter.networkKbps)
        // Pun bafer: ništa se ne skida, brzina mreže ostaje izmerena.
        meter.sample(bytes = 0, elapsedMs = 1_000, mediaMs = 0, loading = false)
        assertEquals(2_000, meter.networkKbps)
    }

    @Test
    fun `stream bitrate comes from bytes per second of media`() {
        val meter = NetworkMeter()
        // Mreža daje 2 Mbit/s, a snimak traži 4 Mbit/s: za sekundu stigne pola sekunde snimka.
        repeat(5) { meter.sample(bytes = 250_000, elapsedMs = 1_000, mediaMs = 500, loading = true) }
        assertEquals(0, meter.streamKbps)
        repeat(5) { meter.sample(bytes = 250_000, elapsedMs = 1_000, mediaMs = 500, loading = true) }
        assertEquals(4_000, meter.streamKbps)
        assertEquals(2_000, meter.networkKbps)
    }

    @Test
    fun `seek jumps are skipped`() {
        val meter = NetworkMeter()
        repeat(10) { meter.sample(bytes = 250_000, elapsedMs = 1_000, mediaMs = 500, loading = true) }
        meter.sample(bytes = 10_000, elapsedMs = 1_000, mediaMs = -600_000, loading = true)
        meter.sample(bytes = 10_000, elapsedMs = 1_000, mediaMs = 600_000, loading = true)
        assertEquals(4_000, meter.streamKbps)
    }

    @Test
    fun `reset forgets measurements`() {
        val meter = NetworkMeter()
        repeat(10) { meter.sample(bytes = 250_000, elapsedMs = 1_000, mediaMs = 500, loading = true) }
        meter.reset()
        assertEquals(0, meter.networkKbps)
        assertEquals(0, meter.streamKbps)
    }
}
