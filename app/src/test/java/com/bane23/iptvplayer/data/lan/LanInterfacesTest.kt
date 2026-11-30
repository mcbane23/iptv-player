package com.bane23.iptvplayer.data.lan

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class LanInterfacesTest {
    @Test
    fun mobileDataAndVpnAreNotHome() {
        listOf("rmnet_data0", "ccmni1", "tun0", "ppp0", "v4-rmnet_data0", "ipsec0").forEach {
            assertTrue(it, LanInterfaces.isNotHome(it))
        }
    }

    @Test
    fun wifiAndCableAreHome() {
        listOf("wlan0", "eth0", "swlan0").forEach { assertFalse(it, LanInterfaces.isNotHome(it)) }
    }

    @Test
    fun wifiComesFirst() {
        val sorted = listOf("unknown0", "eth0", "wlan0").sortedBy { LanInterfaces.rank(it) }
        assertEquals(listOf("eth0", "wlan0", "unknown0"), sorted)
    }
}
