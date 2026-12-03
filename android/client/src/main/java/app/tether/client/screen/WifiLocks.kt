package app.tether.client.screen

import android.content.Context
import android.net.wifi.WifiManager

/**
 * Keeps Wi-Fi out of power saving while the remote screen is shown. Low-latency mode is the best,
 * but Android honours it only while the app is in front; high-performance mode covers the rest.
 */
class WifiLocks(context: Context) {
    private val locks: List<WifiManager.WifiLock> = runCatching {
        val wm = context.getSystemService(Context.WIFI_SERVICE) as WifiManager
        @Suppress("DEPRECATION")
        listOf(WifiManager.WIFI_MODE_FULL_LOW_LATENCY to "tether:screen", WifiManager.WIFI_MODE_FULL_HIGH_PERF to "tether:screen-hp")
            .mapNotNull { (mode, tag) -> runCatching { wm.createWifiLock(mode, tag).apply { setReferenceCounted(false) } }.getOrNull() }
    }.getOrDefault(emptyList())

    val count get() = locks.size
    val held get() = locks.count { it.isHeld }

    fun acquire() = locks.forEach { runCatching { it.acquire() } }
    fun release() = locks.forEach { runCatching { it.release() } }
}
