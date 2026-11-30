package app.tether.client.screen

import java.net.Inet4Address
import java.net.NetworkInterface

/** This phone's local IPv4 networks (Wi-Fi, a hotspot it joined or hosts, a VPN), never the mobile data link. */
fun localNets(): List<ScreenModel.Net> = runCatching {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { ni -> ni.isUp && !ni.isLoopback && MOBILE.none { ni.name.startsWith(it) } }
        .flatMap { ni ->
            ni.interfaceAddresses.mapNotNull { ia ->
                (ia.address as? Inet4Address)?.takeIf { !it.isLinkLocalAddress }?.hostAddress?.let { ScreenModel.Net(it, ia.networkPrefixLength.toInt()) }
            }
        }
}.getOrDefault(emptyList())

private val MOBILE = listOf("rmnet", "ccmni", "r_rmnet", "v4-", "clat", "dummy", "seth", "pdp", "rev_rmnet", "ifb", "sit", "ip6tnl", "p2p")
