package com.bane23.iptvplayer.data.lan

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import dagger.hilt.android.qualifiers.ApplicationContext
import java.net.InetAddress
import java.net.Socket
import java.net.SocketException
import javax.inject.Inject
import javax.inject.Singleton
import javax.net.SocketFactory

/**
 * Veze ka aplikaciji na TV-u u kućnoj mreži. Kad je na telefonu uključen VPN, obična veza ide kroz
 * VPN i do TV-a nikad ne stigne (istekne čekanje), iako TV vidi oglašavanje. Zato se veza vezuje
 * direktno za Wi-Fi ili kabl. Ako takve mreže nema, ili VPN ne dozvoljava zaobilaženje (većina, npr.
 * WireGuard), ide uobičajenim putem; to radi kad VPN propušta kućnu mrežu (npr. „Exclude private IPs”).
 */
@Singleton
class LanSocketFactory @Inject constructor(@ApplicationContext context: Context) : SocketFactory() {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    /** Wi-Fi pre kabla; mreža koja je i sama VPN se preskače. Bira se pri svakoj vezi, jer se mreža menja. */
    private fun factory(): SocketFactory {
        val manager = connectivity ?: return getDefault()
        val network = try {
            @Suppress("DEPRECATION")
            manager.allNetworks
                .mapNotNull { network -> manager.getNetworkCapabilities(network)?.let { network to it } }
                .filter { (_, caps) -> !caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN) }
                .sortedBy { (_, caps) -> rank(caps) }
                .firstOrNull { (_, caps) -> rank(caps) < OTHER }
                ?.first
        } catch (_: RuntimeException) {
            null
        }
        return network?.socketFactory ?: getDefault()
    }

    private fun rank(caps: NetworkCapabilities): Int = when {
        caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) -> 0
        caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET) -> 1
        else -> OTHER
    }

    /** Da li je na telefonu uključen VPN, da poruka o grešci može da kaže šta da se proveri. */
    fun vpnActive(): Boolean {
        val manager = connectivity ?: return false
        return try {
            @Suppress("DEPRECATION")
            manager.allNetworks.any { manager.getNetworkCapabilities(it)?.hasTransport(NetworkCapabilities.TRANSPORT_VPN) == true }
        } catch (_: RuntimeException) {
            false
        }
    }

    // VPN koji ne dozvoljava zaobilaženje odbija vezivanje za Wi-Fi (EPERM); tada ide uobičajeni put.
    override fun createSocket(): Socket = try {
        factory().createSocket()
    } catch (_: SocketException) {
        getDefault().createSocket()
    }

    override fun createSocket(host: String?, port: Int): Socket = factory().createSocket(host, port)

    override fun createSocket(host: String?, port: Int, localHost: InetAddress?, localPort: Int): Socket =
        factory().createSocket(host, port, localHost, localPort)

    override fun createSocket(host: InetAddress?, port: Int): Socket = factory().createSocket(host, port)

    override fun createSocket(address: InetAddress?, port: Int, localAddress: InetAddress?, localPort: Int): Socket =
        factory().createSocket(address, port, localAddress, localPort)

    private companion object {
        const val OTHER = 2
    }
}
