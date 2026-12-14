package com.bane23.iptvplayer.player

import org.junit.Assert.assertEquals
import org.junit.Test

class TsPesTest {
    /** Izmišljen TS paket koji počinje PES sa vremenom [pts] (90 kHz); [adaptation] dodaje polje prilagođavanja. */
    private fun pesPacket(pts: Long, stream: Int = 0xE0, adaptation: Int = 0): ByteArray {
        val packet = ByteArray(TsPes.PACKET) { 0xFF.toByte() }
        packet[0] = 0x47
        packet[1] = 0x41
        packet[2] = 0x00
        var at = 4
        if (adaptation > 0) {
            packet[3] = 0x30
            packet[4] = adaptation.toByte()
            for (i in 0 until adaptation) packet[5 + i] = 0
            at = 5 + adaptation
        } else {
            packet[3] = 0x10
        }
        val pes = intArrayOf(
            0, 0, 1, stream, 0, 0, 0x80, 0x80, 5,
            (0x21 or ((pts shr 29) and 0x0E).toInt()),
            ((pts shr 22) and 0xFF).toInt(),
            (((pts shr 14) and 0xFE) or 1).toInt(),
            ((pts shr 7) and 0xFF).toInt(),
            (((pts shl 1) and 0xFE) or 1).toInt(),
        )
        pes.forEachIndexed { i, v -> packet[at + i] = v.toByte() }
        return packet
    }

    /** Izmišljen TS paket bez vremena (nastavak podataka). */
    private fun plainPacket() = ByteArray(TsPes.PACKET) { 0x11 }.also {
        it[0] = 0x47
        it[1] = 0x01
        it[3] = 0x10
    }

    @Test
    fun `reads the time of a packet that starts a picture`() {
        val data = pesPacket(8_589_934_000L) + plainPacket()
        assertEquals(0, TsPes.find(data, data.size))
        assertEquals(8_589_934_000L, TsPes.pts(data, 0))
    }

    @Test
    fun `skips noise and packets without time`() {
        val noise = ByteArray(50) { 0x47 }
        val data = noise + plainPacket() + pesPacket(900_000, stream = 0xC0, adaptation = 7) + plainPacket()
        val at = TsPes.find(data, data.size)
        assertEquals(noise.size + TsPes.PACKET, at)
        assertEquals(900_000L, TsPes.pts(data, at))
    }

    @Test
    fun `nothing found when no packet carries time or the packet is cut off`() {
        val data = plainPacket() + plainPacket()
        assertEquals(-1, TsPes.find(data, data.size))
        val cut = pesPacket(1).copyOf(100)
        assertEquals(-1, TsPes.find(cut, cut.size))
    }

    @Test
    fun `elapsed time counts across the wrap and never goes below zero`() {
        assertEquals(10_000_000L, TsPes.elapsedUs(90_000, 990_000))
        assertEquals(1_000_000L, TsPes.elapsedUs((1L shl 33) - 45_000, 45_000))
        assertEquals(0L, TsPes.elapsedUs(900_000, 899_000))
    }
}
