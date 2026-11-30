package app.tether.screen

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Settings
import android.util.Log
import app.tether.R
import app.tether.TetherApp
import app.tether.adb.Adb
import app.tether.core.screen.ScreenKeys
import app.tether.core.screen.ScreenWire
import app.tether.link.LinkLog
import org.json.JSONArray
import org.json.JSONObject
import java.net.Inet4Address
import java.net.NetworkInterface

/**
 * Starts and stops the remote screen's server on this phone (docs/REMOTE-SCREEN.md). Off until the owner turns it on
 * in Settings. A session is one server process for one connection: started on a client's request, stopped when the
 * client closes the viewer, its link drops, or the owner taps Stop in the notification shown meanwhile.
 */
object ScreenSessions {
    const val PREF_ON = "screen_remote"
    private const val PREF_KEYBOARD_BEFORE = "screen_keyboard_before"
    private const val TAG = "TetherScreen"
    private const val CH = "screen"
    private const val NOTIF = 31

    /** The session's local channel for Tether's keyboard ([RemoteKeyboard]), while one runs. */
    class Local(val port: Int, val token: String)
    @Volatile var local: Local? = null; private set
    @Volatile var running = false; private set

    fun enabled(app: TetherApp) = app.prefs.getBoolean(PREF_ON, false)

    /** One local address and its prefix, for the client to tell whether it can reach it. */
    data class Addr(val ip: String, val prefix: Int)

    /**
     * This phone's addresses a client on the same local network can reach: Wi-Fi, its hotspot, Ethernet, a VPN; never
     * the mobile network (carrier addresses are not reachable from a phone beside it).
     */
    fun addrs(): List<Addr> = runCatching {
        NetworkInterface.getNetworkInterfaces().toList().filter { it.isUp && !it.isLoopback && usable(it.name) }.flatMap { ni ->
            ni.interfaceAddresses.mapNotNull { ia ->
                (ia.address as? Inet4Address)?.takeIf { !it.isLoopbackAddress && !it.isLinkLocalAddress }
                    ?.let { Addr(it.hostAddress ?: return@mapNotNull null, ia.networkPrefixLength.toInt()) }
            }
        }
    }.getOrDefault(emptyList())

    /** Interface names that are a local network (not the mobile data link or its translators). */
    fun usable(name: String): Boolean = MOBILE.none { name.startsWith(it) }
    private val MOBILE = listOf("rmnet", "ccmni", "r_rmnet", "v4-", "clat", "dummy", "seth", "pdp", "rev_rmnet", "ifb", "sit", "ip6tnl", "p2p")

    fun statusJson(app: TetherApp): JSONObject = JSONObject().put(ScreenWire.STATUS_ON, enabled(app)).apply {
        if (enabled(app)) put(ScreenWire.STATUS_ADDRS, JSONArray(addrs().map { JSONObject().put("ip", it.ip).put("prefix", it.prefix) }))
    }

    /** The answer to a client's start: the offer, or `{err}`. Blocks (the debugging connection): not on the main thread. */
    @Synchronized fun start(app: TetherApp, maxW: Int, bitRate: Int): JSONObject {
        if (!enabled(app)) return err(ScreenWire.Refused.OFF)
        val addrs = addrs()
        if (addrs.isEmpty()) return err(ScreenWire.Refused.NO_NETWORK)
        if (!Adb.hasSecureSettings(app) || !(app.prefs.getBoolean("adb_paired", false) || app.prefs.getBoolean(Adb.PREF_LEGACY, false)))
            return err(ScreenWire.Refused.NO_ADB)
        val keys = ScreenKeys.fresh()
        val rnd = java.security.SecureRandom()
        val port = 20_000 + rnd.nextInt(40_000)
        var localPort = 20_000 + rnd.nextInt(40_000)
        while (localPort == port) localPort = 20_000 + rnd.nextInt(40_000)
        val token = ScreenWire.hex(ScreenWire.random(16))
        val ours = "${app.packageName}/${RemoteKeyboard::class.java.name}"
        val current = Settings.Secure.getString(app.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD).orEmpty()
        // The keyboard to put back: what was used before, unless that is ours (a session that did not end cleanly).
        val before = (if (current.isNotEmpty() && current != ours) current else app.prefs.getString(PREF_KEYBOARD_BEFORE, null).orEmpty())
            .takeIf { SAFE.matches(it) }.orEmpty()
        if (before.isNotEmpty()) app.prefs.edit().putString(PREF_KEYBOARD_BEFORE, before).apply()
        val args = listOf(port, ScreenWire.hex(keys.key), ScreenWire.hex(keys.ivDown), ScreenWire.hex(keys.ivUp), maxW.coerceIn(360, 2160),
            bitRate.coerceIn(500_000, 20_000_000), localPort, token, ours, before.ifEmpty { "null" }).joinToString(" ")
        local = Local(localPort, token)
        val apk = app.applicationInfo.sourceDir
        val cmd = "pkill -f 'app[.]tether[.]screen[.]ScreenServer' 2>/dev/null; sleep 0.2; " +
            "(S=ScreenServer; setsid sh -c \"CLASSPATH=$apk exec app_process / app.tether.screen.\$S $args\" " +
            "</dev/null >/data/local/tmp/tether-screen.log 2>&1 &); sleep 0.5; echo launched"
        val r = runCatching { Adb.get(app).shell(cmd) }
        if (r.getOrNull()?.contains("launched") != true || !listening(port)) {
            local = null
            Log.w(TAG, "screen server not started: ${r.exceptionOrNull()?.message ?: r.getOrNull()}")
            LinkLog.add("remote screen: the server did not start listening")
            serverLog(app)
            return err(ScreenWire.Refused.FAILED)
        }
        running = true
        LinkLog.add("remote screen: started for a client")
        notify(app, true)
        return JSONObject().put("addrs", JSONArray(addrs.map { it.ip })).put("port", port).put("key", ScreenWire.hex(keys.key))
            .put("ivd", ScreenWire.hex(keys.ivDown)).put("ivu", ScreenWire.hex(keys.ivUp))
    }

    /**
     * Whether the server listens on [port] within a few seconds: the client is told to connect only then (it starts as
     * its own process, a second or two after the launch returns). The probe sends nothing, so the server just closes it.
     */
    private fun listening(port: Int, waitMs: Long = 8000): Boolean {
        val until = System.currentTimeMillis() + waitMs
        while (System.currentTimeMillis() < until) {
            val ok = runCatching { java.net.Socket().use { it.connect(java.net.InetSocketAddress("127.0.0.1", port), 500) } }.isSuccess
            if (ok) return true
            Thread.sleep(150)
        }
        return false
    }

    /** The server's own log (its last lines) into the link log, so a problem report shows what it did. */
    private fun serverLog(app: TetherApp) {
        val tail = runCatching { Adb.get(app).shell("tail -n 25 /data/local/tmp/tether-screen.log 2>/dev/null") }.getOrNull().orEmpty()
        tail.lines().filter { it.isNotBlank() }.forEach { LinkLog.add("remote screen server: ${it.take(220)}") }
    }

    /** Ends the session (the server also ends by itself when its connection closes). Blocks briefly. */
    @Synchronized fun stop(app: TetherApp) {
        if (!running && local == null) return
        running = false; local = null
        serverLog(app)
        runCatching { Adb.get(app).shell("pkill -f 'app[.]tether[.]screen[.]ScreenServer' 2>/dev/null; echo stopped") }
        notify(app, false)
        LinkLog.add("remote screen: stopped")
    }

    /**
     * After a crash or a restart mid-session Tether's keyboard may still be the phone's keyboard: put the one from before
     * back (called when the app starts).
     */
    fun repairKeyboard(app: TetherApp) {
        if (running) return
        val ours = "${app.packageName}/${RemoteKeyboard::class.java.name}"
        if (Settings.Secure.getString(app.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) != ours) return
        val before = app.prefs.getString(PREF_KEYBOARD_BEFORE, null)?.takeIf { SAFE.matches(it) }
        runCatching { Adb.get(app).shell((if (before != null) "ime set $before" else "ime reset") + "; ime disable $ours") }
    }

    private val SAFE = Regex("[A-Za-z0-9._/]{3,200}")

    private fun err(code: String) = JSONObject().put("err", code)

    private fun notify(app: TetherApp, on: Boolean) {
        val nm = app.getSystemService(NotificationManager::class.java) ?: return
        if (!on) { nm.cancel(NOTIF); return }
        nm.createNotificationChannel(NotificationChannel(CH, app.getString(R.string.channel_screen), NotificationManager.IMPORTANCE_LOW))
        val stop = PendingIntent.getBroadcast(app, NOTIF, Intent(app, ScreenStopReceiver::class.java), PendingIntent.FLAG_IMMUTABLE)
        runCatching {
            nm.notify(NOTIF, Notification.Builder(app, CH).setSmallIcon(R.drawable.ic_tether).setOngoing(true)
                .setContentTitle(app.getString(R.string.screen_viewing_title)).setContentText(app.getString(R.string.screen_viewing_text))
                .addAction(Notification.Action.Builder(null, app.getString(R.string.screen_stop), stop).build()).build())
        }
    }
}

/** Stop in the "being viewed" notification. */
class ScreenStopReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val app = context.applicationContext as TetherApp
        val done = goAsync()
        Thread { try { ScreenSessions.stop(app) } finally { done.finish() } }.start()
    }
}
