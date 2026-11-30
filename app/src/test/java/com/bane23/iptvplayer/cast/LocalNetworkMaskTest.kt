package com.bane23.iptvplayer.cast

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LocalNetworkMaskTest {
    private fun ip(vararg parts: Int) = ByteArray(parts.size) { parts[it].toByte() }

    @Test
    fun sameSlash24() {
        assertTrue(LocalNetworkMask.sameNetwork(ip(192, 168, 100, 20), ip(192, 168, 100, 31), 24))
    }

    @Test
    fun otherSlash24() {
        assertFalse(LocalNetworkMask.sameNetwork(ip(192, 168, 100, 20), ip(192, 168, 1, 31), 24))
    }

    @Test
    fun slash16CoversNeighbours() {
        assertTrue(LocalNetworkMask.sameNetwork(ip(10, 0, 1, 5), ip(10, 0, 200, 7), 16))
    }

    @Test
    fun partialByteMask() {
        assertTrue(LocalNetworkMask.sameNetwork(ip(172, 16, 0, 10), ip(172, 16, 0, 100), 25))
        assertFalse(LocalNetworkMask.sameNetwork(ip(172, 16, 0, 10), ip(172, 16, 0, 200), 25))
    }

    @Test
    fun invalidPrefixKeepsDevice() {
        assertTrue(LocalNetworkMask.sameNetwork(ip(192, 168, 1, 1), ip(10, 0, 0, 1), 0))
    }
}
