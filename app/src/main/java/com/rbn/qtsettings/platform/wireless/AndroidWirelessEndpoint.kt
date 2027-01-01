package com.rbn.qtsettings.platform.wireless

import android.content.Context
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress

class AndroidWirelessEndpoint(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    @Suppress("DEPRECATION") // This user action looks up the current Wi-Fi/Ethernet link once.
    fun address(): InetAddress? {
        val networks = listOfNotNull(connectivity.activeNetwork) + connectivity.allNetworks
        val addresses = networks.distinct().mapNotNull { network ->
            val capabilities = connectivity.getNetworkCapabilities(network) ?: return@mapNotNull null
            if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
                (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                    !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
                return@mapNotNull null
            }
            connectivity.getLinkProperties(network)?.linkAddresses
        }.flatten().map { it.address }.filterNot { it.isLoopbackAddress || it.isLinkLocalAddress }
        return addresses.firstOrNull { it is Inet4Address } ?: addresses.firstOrNull { it is Inet6Address }
    }
}

internal fun wirelessEndpoint(address: InetAddress, port: Int): String {
    val host = address.hostAddress.substringBefore('%')
    return if (address is Inet6Address) "[$host]:$port" else "$host:$port"
}
