package dev.auvia

import android.content.Context
import android.net.ConnectivityManager
import android.net.Network
import android.net.NetworkCapabilities
import java.net.Inet4Address

internal data class WifiSyncLink(val network: Network, val address: Inet4Address, val prefix: Int)

/** Restrict the session to an actual Wi-Fi interface with a private IPv4 subnet. */
@Suppress("DEPRECATION")
internal fun wifiSyncLink(context: Context): WifiSyncLink? {
    val manager = context.getSystemService(ConnectivityManager::class.java) ?: return null
    return manager.allNetworks.firstNotNullOfOrNull { network ->
        val caps = manager.getNetworkCapabilities(network)
        if (caps == null || !caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_VPN))
            return@firstNotNullOfOrNull null
        manager.getLinkProperties(network)?.linkAddresses?.firstNotNullOfOrNull addressLoop@ { link ->
            val address = link.address as? Inet4Address ?: return@addressLoop null
            if (privateLanAddress(address.hostAddress.orEmpty()) != null && link.prefixLength in 8..30)
                WifiSyncLink(network, address, link.prefixLength) else null
        }
    }
}
