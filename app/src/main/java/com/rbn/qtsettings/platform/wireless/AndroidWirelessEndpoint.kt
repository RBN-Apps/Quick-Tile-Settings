package com.rbn.qtsettings.platform.wireless

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address
import java.net.Inet6Address
import java.net.InetAddress
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidWirelessEndpoint(context: Context) {
    private val connectivity = context.getSystemService(ConnectivityManager::class.java)

    @Suppress("DEPRECATION") // This user action looks up the current Wi-Fi/Ethernet link once.
    suspend fun address(): InetAddress? = withContext(Dispatchers.IO) {
        val active = connectivity.activeNetwork
        val activeAddresses = active?.let(::addresses).orEmpty()
        activeAddresses.firstOrNull { it is Inet4Address }?.let { return@withContext it }
        var ipv6 = activeAddresses.firstOrNull { it is Inet6Address }
        for (network in connectivity.allNetworks) {
            if (network == active) continue
            val addresses = addresses(network)
            addresses.firstOrNull { it is Inet4Address }?.let { return@withContext it }
            if (ipv6 == null) ipv6 = addresses.firstOrNull { it is Inet6Address }
        }
        ipv6
    }

    private fun addresses(network: Network): List<InetAddress> {
        val capabilities = connectivity.getNetworkCapabilities(network) ?: return emptyList()
        if (capabilities.hasTransport(NetworkCapabilities.TRANSPORT_VPN) ||
            (!capabilities.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) &&
                !capabilities.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET))) {
            return emptyList()
        }
        return connectivity.getLinkProperties(network)?.linkAddresses.orEmpty().map { it.address }
            .filterNot { it.isLoopbackAddress || it.isLinkLocalAddress }
    }
}

internal fun wirelessEndpoint(address: InetAddress, port: Int): String {
    val host = address.hostAddress.substringBefore('%')
    return if (address is Inet6Address) "[$host]:$port" else "$host:$port"
}
