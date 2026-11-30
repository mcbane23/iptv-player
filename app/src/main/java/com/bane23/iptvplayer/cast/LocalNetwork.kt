package com.bane23.iptvplayer.cast

import java.net.Inet4Address
import java.net.InetAddress
import java.net.NetworkInterface
import java.net.SocketException

/** Kućna mreža na kojoj je telefon sada (IPv4 adresa i dužina prefiksa). */
class LocalNetwork(private val address: ByteArray, private val prefixLength: Int) {
    /** Da li je [other] u istoj mreži. Adresa koja nije IPv4 (ili je nema) se ne odbacuje. */
    fun contains(other: InetAddress?): Boolean {
        if (other !is Inet4Address) return true
        return LocalNetworkMask.sameNetwork(address, other.address, prefixLength)
    }

    companion object {
        /** Trenutna mreža, ili null kad telefon nije u kućnoj mreži (tada se ništa ne odbacuje). */
        fun current(): LocalNetwork? = try {
            NetworkInterface.getNetworkInterfaces()?.asSequence().orEmpty()
                .filter { it.isUp && !it.isLoopback }
                .flatMap { it.interfaceAddresses.asSequence() }
                .firstOrNull { (it.address as? Inet4Address)?.isSiteLocalAddress == true }
                ?.let { LocalNetwork(it.address.address, it.networkPrefixLength.toInt()) }
        } catch (_: SocketException) {
            null
        }
    }
}

/** Poređenje adresa po maski, bez Android klasa, da može da se testira. */
object LocalNetworkMask {
    fun sameNetwork(a: ByteArray, b: ByteArray, prefixLength: Int): Boolean {
        if (a.size != b.size || prefixLength !in 1..(a.size * 8)) return true
        var bits = prefixLength
        for (i in a.indices) {
            if (bits <= 0) return true
            val take = minOf(bits, 8)
            val mask = (0xFF shl (8 - take)) and 0xFF
            if ((a[i].toInt() and mask) != (b[i].toInt() and mask)) return false
            bits -= take
        }
        return true
    }
}
