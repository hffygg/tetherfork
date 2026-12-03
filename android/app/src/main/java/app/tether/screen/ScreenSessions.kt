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
    /** The running server was started by the call helper: stop it (and read its log) the same way. */
    @Volatile private var byHelper = false

    fun enabled(app: TetherApp) = app.prefs.getBoolean(PREF_ON, false)

    /** One local address and its prefix, for the client to tell whether it can reach it. */
    data class Addr(val ip: String, val prefix: Int)

    /**
     * This phone's addresses a client on the same local network can reach: Wi-Fi, its hotspot, Ethernet, a VPN; never
     * the mobile network (carrier addresses are not reachable from a phone beside it).
     */
    @Volatile private var addrsCache: Pair<Long, List<Addr>>? = null

    /** [lookUpAddrs], at most every 10 s: the status (which carries them) goes out often. */
    fun addrs(fresh: Boolean = false): List<Addr> {
        val now = android.os.SystemClock.elapsedRealtime()
        addrsCache?.let { (at, a) -> if (!fresh && now - at < 10_000) return a }
        return lookUpAddrs().also { addrsCache = now to it }
    }

    private fun lookUpAddrs(): List<Addr> = runCatching {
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
    /**
     * Dial-back: the client's own addresses and listening port, and a one-time token it checks. The server connects out
     * to it as well as waiting for it, as a hotspot may let only one direction through.
     */
    class Back(val addrs: List<String>, val port: Int, val token: String) {
        companion object {
            private val IP = Regex("\\d{1,3}(\\.\\d{1,3}){3}")
            private val TOKEN = Regex("[0-9a-f]{32}")
            fun of(b: JSONObject): Back? {
                val a = b.optJSONArray("back") ?: return null
                val ips = (0 until minOf(a.length(), 8)).map { a.optString(it) }.filter { IP.matches(it) }
                val port = b.optInt("bport"); val token = b.optString("btok")
                return if (ips.isEmpty() || port !in 1024..65535 || !TOKEN.matches(token)) null else Back(ips, port, token)
            }
        }
    }

    /** Whether [ip] is on the same network as one of [ours] (only there may the server connect out). */
    fun onOurNetwork(ip: String, ours: List<Addr>): Boolean {
        fun bits(a: String) = a.split('.').fold(0L) { acc, p -> (acc shl 8) or (p.toLongOrNull() ?: return -1L) }
        val x = bits(ip); if (x < 0) return false
        return ours.any { o ->
            val y = bits(o.ip); val p = o.prefix.coerceIn(8, 32)
            val mask = (0xffffffffL shl (32 - p)) and 0xffffffffL
            y >= 0 && (x and mask) == (y and mask) && x != y
        }
    }

    @Synchronized fun start(app: TetherApp, maxW: Int, bitRate: Int, back: Back? = null): JSONObject {
        LinkLog.add("remote screen: a client asks for it")
        if (!enabled(app)) return err(ScreenWire.Refused.OFF)
        val addrs = addrs(fresh = true)
        if (addrs.isEmpty()) return err(ScreenWire.Refused.NO_NETWORK)
        // The call helper, when it runs, starts the server without the debugging connection (off with a hotspot).
        val helperUp = runCatching { app.hub.helper.connected || app.hub.helper.tryConnect() }.getOrDefault(false)
        if (!helperUp && (!Adb.hasSecureSettings(app) || !(app.prefs.getBoolean("adb_paired", false) || app.prefs.getBoolean(Adb.PREF_LEGACY, false))))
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
        val argList = listOf(port, ScreenWire.hex(keys.key), ScreenWire.hex(keys.ivDown), ScreenWire.hex(keys.ivUp), maxW.coerceIn(360, 2160),
            bitRate.coerceIn(500_000, 20_000_000), localPort, token, ours, before.ifEmpty { "null" }).map { it.toString() } +
            (back?.addrs?.filter { onOurNetwork(it, addrs) }?.takeIf { it.isNotEmpty() }
                ?.let { listOf(it.joinToString(","), back.port.toString(), back.token) } ?: emptyList())
        if (back != null) LinkLog.add("remote screen: dial-back ${if (argList.size > 10) "on" else "off (the client is on another network)"}")
        val args = argList.joinToString(" ")
        local = Local(localPort, token)
        val apk = app.applicationInfo.sourceDir
        val cmd = "pkill -f 'app[.]tether[.]screen[.]ScreenServer' 2>/dev/null; sleep 0.2; " +
            "(S=ScreenServer; setsid sh -c \"CLASSPATH=$apk exec app_process / app.tether.screen.\$S $args\" " +
            "</dev/null >/data/local/tmp/tether-screen.log 2>&1 &); sleep 0.5; echo launched"
        // Twice at most. The launch's answer can be lost while the server did start: then it is listening and used.
        var up = false
        // First through the helper: no debugging connection needed, and quicker.
        val viaHelper = runCatching { app.hub.helper.screen(JSONObject().put("start", JSONArray(argList))) }.getOrNull()
        if (viaHelper != null) {
            up = viaHelper.optBoolean("ok") && listening(port, 8000)
            LinkLog.add("remote screen: started by the call helper: " + if (up) "listening" else viaHelper.optString("err", "not listening"))
            if (up) byHelper = true
        }
        if (!up) for (attempt in 1..2) {
            val r = sh(app, cmd, 8, until = "launched")
            up = listening(port, if (r.contains("launched")) 8000 else 1500)
            if (up) { byHelper = false; break }
            LinkLog.add("remote screen: launch attempt $attempt: ${r.ifBlank { "no answer" }.take(160)}, not listening")
        }
        if (!up) {
            local = null
            serverLog(app)
            return err(ScreenWire.Refused.FAILED)
        }
        running = true
        LinkLog.add("remote screen: server listening on ${addrs.size} address(es), offer sent")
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
        val fromHelper = runCatching { app.hub.helper.screen(JSONObject().put("log", true)) }.getOrNull()?.optJSONArray("log")
        val tail = fromHelper?.let { j -> List(j.length()) { j.optString(it) }.joinToString("\n") }
            ?: sh(app, "tail -n 25 /data/local/tmp/tether-screen.log 2>/dev/null", 8)
        tail.lines().filter { it.isNotBlank() }.forEach { LinkLog.add("remote screen server: ${it.take(220)}") }
    }

    private val shells = java.util.concurrent.Executors.newCachedThreadPool { r -> Thread(r, "screen-adb").apply { isDaemon = true } }

    /**
     * A command over the debugging connection, given [seconds] at most: a session that stops answering (Wi-Fi changed,
     * adbd restarted) would otherwise block it, and every other user of the connection, for good. On a timeout the
     * connection is dropped so the next command opens a fresh one, as the call helper's launch does. The output, the
     * error, or "" on a timeout.
     */
    private fun sh(app: TetherApp, cmd: String, seconds: Long, until: String? = null): String {
        val f = shells.submit<String> { Adb.get(app).shell(cmd, until) }
        return try { f.get(seconds, java.util.concurrent.TimeUnit.SECONDS) } catch (t: Throwable) {
            f.cancel(true)
            val why = if (t is java.util.concurrent.TimeoutException) "no answer in $seconds s" else ((t.cause ?: t).message ?: t.javaClass.simpleName)
            Log.w(TAG, "adb: $why")
            Adb.reset()
            "error: $why"
        }
    }

    /** Ends the session (the server also ends by itself when its connection closes). Blocks briefly. */
    @Synchronized fun stop(app: TetherApp) {
        if (!running && local == null) return
        running = false; local = null
        serverLog(app)
        val helperStopped = byHelper && runCatching { app.hub.helper.screen(JSONObject().put("stop", true)) }.getOrNull()?.optBoolean("ok") == true
        // Read up to "stopped" only: adbd may keep the stream open after the command is done.
        if (!helperStopped) sh(app, "pkill -f 'app[.]tether[.]screen[.]ScreenServer' 2>/dev/null; echo stopped", 8, until = "stopped")
        notify(app, false)
        LinkLog.add("remote screen: stopped")
    }

    /**
     * After a crash or a restart mid-session Tether's keyboard may still be the phone's keyboard: put the one from before
     * back (called when the app starts).
     */
    fun repairKeyboard(app: TetherApp) {
        if (running) return
        // The display's refresh rate too, if a session ended without putting it back (no server running now).
        if (enabled(app)) sh(app, "pgrep -f 'app[.]tether[.]screen[.]ScreenServer' >/dev/null || " +
            "{ [ -f $RESTORE ] && sh $RESTORE; rm -f $RESTORE; }; echo done", 8, until = "done")
        val ours = "${app.packageName}/${RemoteKeyboard::class.java.name}"
        if (Settings.Secure.getString(app.contentResolver, Settings.Secure.DEFAULT_INPUT_METHOD) != ours) return
        val before = app.prefs.getString(PREF_KEYBOARD_BEFORE, null)?.takeIf { SAFE.matches(it) }
        sh(app, (if (before != null) "ime set $before" else "ime reset") + "; ime disable $ours", 10)
    }

    private val SAFE = Regex("[A-Za-z0-9._/]{3,200}")
    /** Written by the screen server: the display settings it changed for a session, to put back. */
    private const val RESTORE = "/data/local/tmp/tether-screen-restore.sh"

    private fun err(code: String): JSONObject {
        LinkLog.add("remote screen: refused ($code)")
        return JSONObject().put("err", code)
    }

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
