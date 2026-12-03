package app.tether.client.screen

import java.net.Inet4Address
import java.net.NetworkInterface

private var cached: Pair<Long, List<ScreenModel.Net>>? = null

/**
 * This phone's local IPv4 networks (Wi-Fi, a hotspot it joined or hosts, a VPN), never the mobile data link. Looked up
 * at most every 10 s ([fresh]: now): the Link tab asks on every redraw.
 */
@Synchronized fun localNets(fresh: Boolean = false): List<ScreenModel.Net> {
    val now = android.os.SystemClock.elapsedRealtime()
    cached?.let { (at, nets) -> if (!fresh && now - at < 10_000) return nets }
    return lookUp().also { cached = now to it }
}

private fun lookUp(): List<ScreenModel.Net> = runCatching {
    NetworkInterface.getNetworkInterfaces().toList()
        .filter { ni -> ni.isUp && !ni.isLoopback && MOBILE.none { ni.name.startsWith(it) } }
        .flatMap { ni ->
            ni.interfaceAddresses.mapNotNull { ia ->
                (ia.address as? Inet4Address)?.takeIf { !it.isLinkLocalAddress }?.hostAddress?.let { ScreenModel.Net(it, ia.networkPrefixLength.toInt()) }
            }
        }
}.getOrDefault(emptyList())

private val MOBILE = listOf("rmnet", "ccmni", "r_rmnet", "v4-", "clat", "dummy", "seth", "pdp", "rev_rmnet", "ifb", "sit", "ip6tnl", "p2p")

/**
 * Ties [socket] to the network [ip] is on (the Wi-Fi or hotspot both phones share). Without it Android sends the
 * connection over its default network, which is mobile data while that Wi-Fi has no internet (the Android phone's
 * hotspot with its mobile data off): the phone on the hotspot could not be reached. No match: left as it is.
 */
fun bindToLocalNetwork(context: android.content.Context, socket: java.net.Socket, ip: String) {
    // Any failure here (a missing permission, a network that just went away) leaves the socket unbound, as before:
    // the connection is still tried, on whichever network Android picks.
    runCatching {
        val cm = context.getSystemService(android.net.ConnectivityManager::class.java) ?: return
        val target = ScreenModel.Net(ip, 32)
        @Suppress("DEPRECATION") val networks = cm.allNetworks
        val net = networks.firstOrNull { n ->
            cm.getLinkProperties(n)?.linkAddresses.orEmpty().any { la ->
                (la.address as? Inet4Address)?.hostAddress?.let { ScreenModel.sameNetwork(ScreenModel.Net(it, la.prefixLength), target) } == true
            }
        } ?: return
        net.bindSocket(socket)
    }
}
