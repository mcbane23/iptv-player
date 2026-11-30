package com.bane23.iptvplayer.cast

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.InetAddress

/** Kućna mreža na kojoj je telefon sada (IPv4 adresa i dužina prefiksa). */
class LocalNetwork(private val address: ByteArray, private val prefixLength: Int) {
    /** Da li je [other] u istoj mreži. Adresa koja nije IPv4 (ili je nema) se ne odbacuje. */
    fun contains(other: InetAddress?): Boolean {
        if (other !is Inet4Address) return true
        return LocalNetworkMask.sameNetwork(address, other.address, prefixLength)
    }

    companion object {
        /**
         * Wi-Fi (ili kablovska) mreža telefona, ili null kad je nema (tada se ništa ne odbacuje).
         * VPN se preskače: njegova adresa nije mreža u kojoj su TV i Chromecast.
         */
        fun current(context: Context): LocalNetwork? = try {
            val manager = context.getSystemService(Context.CONNECTIVITY_SERVICE) as? ConnectivityManager
            @Suppress("DEPRECATION")
            val networks = manager?.allNetworks.orEmpty()
            networks.asSequence()
                .filter { network ->
                    val caps = manager?.getNetworkCapabilities(network)
                    caps != null && !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) &&
                        (caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))
                }
                .flatMap { manager?.getLinkProperties(it)?.linkAddresses.orEmpty().asSequence() }
                .firstOrNull { (it.address as? Inet4Address)?.isSiteLocalAddress == true }
                ?.let { LocalNetwork(it.address.address, it.prefixLength) }
        } catch (_: RuntimeException) {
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
