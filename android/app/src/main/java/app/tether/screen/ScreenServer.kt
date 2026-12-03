package app.tether.screen

import android.os.SystemClock
import android.view.InputDevice
import android.view.KeyEvent
import android.view.MotionEvent
import app.tether.core.screen.Down
import app.tether.core.screen.GcmFrames
import app.tether.core.screen.InFlight
import app.tether.core.screen.NalSplitter
import app.tether.core.screen.ScreenAuth
import app.tether.core.screen.ScreenGeometry
import app.tether.core.screen.ScreenKeys
import app.tether.core.screen.ScreenWire
import app.tether.core.screen.Up
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.InetSocketAddress
import java.net.ServerSocket
import java.net.Socket

/**
 * The remote screen's server on the Android phone (docs/REMOTE-SCREEN.md): its own short-lived process, started as the
 * shell user through Tether's debugging connection when a client opens the remote screen, and gone when it closes.
 * Not the call-audio helper: nothing here can stop call audio, and the link (calls, texts) does not pass through it.
 *
 * It accepts one connection on the local network (proof of the session key, then sealed frames: [ScreenWire]), sends
 * the screen as H.264 from Android's own `screenrecord`, and injects the client's touches and keys into the input
 * system. For typing, Tether's [RemoteKeyboard] is the phone's keyboard during the session (the one used before is put
 * back at the end): it connects to this process on 127.0.0.1 with a one-time token, reports the focused text box, and
 * types what the client sends, in any language.
 *
 * Arguments: `port keyHex ivDownHex ivUpHex maxWidth bitRate localPort localTokenHex keyboardComponent previousKeyboard`
 * and, for dial-back, `clientAddrs(comma-separated) clientPort clientTokenHex`.
 */
object ScreenServer {
    private const val ACCEPT_MS = 20_000
    @Volatile private var record: Process? = null
    @Volatile private var lan: Socket? = null
    @Volatile private var keyboard: DataOutputStream? = null
    private lateinit var down: GcmFrames
    private lateinit var out: DataOutputStream
    /** The picture's quality now (the client can change it during the session). */
    @Volatile private var maxW = 1080
    @Volatile private var bitRate = 6_000_000
    /** The client asked for the phone's display dark (the picture goes on). */
    @Volatile private var dark = false
    /** The lock screen's pattern grid, once found in this session (l, t, r, b). */
    @Volatile private var patternBounds: IntArray? = null

    @JvmStatic fun main(args: Array<String>) {
        try { run(args) } catch (t: Throwable) { log("ended: $t") }
        cleanUp(args)
        System.exit(0)
    }

    /**
     * Connects out to the client's own listening port (dial-back) until [stop]: each connection opens with the one-time
     * token the client sent with its request (over the link), then goes into [into] to prove the key like any other.
     */
    private fun dialBack(addrs: List<String>, port: Int, token: ByteArray, into: java.util.concurrent.BlockingQueue<Socket>, stop: () -> Boolean) {
        var said = false
        while (!stop()) {
            for (a in addrs) {
                if (stop()) return
                val c = Socket()
                val ok = runCatching { c.connect(InetSocketAddress(a, port), 2000); c.getOutputStream().apply { write(token); flush() } }
                if (ok.isSuccess) { log("dial-back: connected to $a"); into.offer(c); return }
                runCatching { c.close() }
                if (!said) { said = true; log("dial-back to $a: ${ok.exceptionOrNull()}") }
            }
            Thread.sleep(500)
        }
    }

    private var restored = false

    private fun cleanUp(args: Array<String>) {
        if (restored) return
        restored = true
        runCatching { record?.destroy() }
        // The display lit again whatever happened (a dark phone nobody controls would look dead).
        if (dark || darkBy != null) runCatching { displayPower(true) }
        restoreSettings()
        // The keyboard used before the session, back (Tether's is only for the session).
        val ours = args.getOrNull(8).orEmpty(); val before = args.getOrNull(9).orEmpty()
        if (ours.isNotEmpty()) {
            if (before.isNotEmpty() && before != "null" && before != ours) sh("ime", "set", before) else sh("ime", "reset")
            sh("ime", "disable", ours)
        }
    }

    private fun run(args: Array<String>) {
        require(args.size >= 10) { "arguments" }
        val port = args[0].toInt()
        val keys = ScreenKeys(ScreenWire.unhex(args[1]), ScreenWire.unhex(args[2]), ScreenWire.unhex(args[3]))
        maxW = args[4].toInt().coerceIn(360, 2160)
        bitRate = args[5].toInt().coerceIn(500_000, 20_000_000)
        val localPort = args[6].toInt()
        val localToken = args[7]
        val ourKeyboard = args[8]
        Runtime.getRuntime().addShutdownHook(Thread { cleanUp(args) })

        // Listening first: the client is told where to connect as soon as this port is open (the app checks it).
        val ss = ServerSocket().apply { reuseAddress = true; bind(InetSocketAddress(port)) }
        log("listening on port $port")
        // A session left over from a crash put its settings back first; then 60 Hz for this one.
        restoreSettings()
        limitRefreshRate()
        // Then Tether's keyboard, for the session only (`ime` takes a few seconds on some phones).
        sh("ime", "enable", ourKeyboard); sh("ime", "set", ourKeyboard)
        log("keyboard: ${sh("settings", "get", "secure", "default_input_method").trim()}")
        Thread({ keyboardLink(localPort, localToken) }, "screen-keyboard").apply { isDaemon = true; start() }

        // The first connection that proves the key; others are closed and the wait goes on (until ACCEPT_MS), so a
        // device on the same network cannot take the session away. Connections come in on the port, or, when the
        // client gave its own addresses (dial-back), go out to it: a hotspot can let one direction through and not the
        // other. Then the port is closed.
        val found = java.util.concurrent.LinkedBlockingQueue<Socket>()
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        Thread({
            while (!done.get()) { val c = runCatching { ss.accept() }.getOrNull() ?: break; found.offer(c) }
        }, "screen-accept").apply { isDaemon = true; start() }
        if (args.size >= 13) {
            val back = args[10].split(',').filter { it.isNotBlank() }; val bport = args[11].toInt(); val btok = ScreenWire.unhex(args[12])
            log("dial-back to ${back.size} address(es)")
            Thread({ dialBack(back, bport, btok, found) { done.get() } }, "screen-dial").apply { isDaemon = true; start() }
        }
        val (s, raw) = try {
            val until = System.currentTimeMillis() + ACCEPT_MS
            var won: Pair<Socket, DataInputStream>? = null
            while (won == null) {
                val left = until - System.currentTimeMillis()
                check(left > 0) { "no client" }
                val c = found.poll(left, java.util.concurrent.TimeUnit.MILLISECONDS) ?: continue
                won = runCatching {
                    val inp = DataInputStream(BufferedInputStream(c.getInputStream()))
                    val challenge = ScreenWire.random(ScreenAuth.CHALLENGE)
                    c.getOutputStream().apply { write(challenge); flush() }
                    val proof = ByteArray(ScreenAuth.PROOF)
                    c.soTimeout = 5000; inp.readFully(proof); c.soTimeout = 0
                    if (ScreenAuth.check(keys.key, challenge, proof)) c to inp else null
                }.getOrNull()
                if (won == null) { log("a connection without the key: closed"); runCatching { c.close() } }
            }
            won!!
        } finally {
            done.set(true)
            runCatching { ss.close() }
            generateSequence { found.poll() }.forEach { runCatching { it.close() } }
        }
        lan = s
        log("client connected and proved the key")
        s.tcpNoDelay = true
        // A roomy send buffer (about a second of video): Wi-Fi, a hotspot's above all, delivers in bursts with pauses of a
        // few hundred ms, and a small buffer held the video back in each pause (it then fell behind every few seconds,
        // even at 1 Mbit/s). How far the picture trails is known from what the client reports received ([InFlight]),
        // so what waits in the socket is still counted; for a client that does not report, it is made small again.
        runCatching { s.sendBufferSize = BIG_SEND_BUFFER }
        // A viewer that vanished (Wi-Fi gone, phone asleep) sends no pings: its session ends, nothing goes on running.
        s.soTimeout = ScreenWire.SILENT_MS
        val rawOut = s.getOutputStream()

        out = DataOutputStream(BufferedOutputStream(rawOut, 64 * 1024))
        down = GcmFrames(keys.key, keys.ivDown)
        val up = GcmFrames(keys.key, keys.ivUp)
        Thread({ commands(raw, up) }, "screen-input").apply { isDaemon = true; start() }
        Thread({
            while (!s.isClosed) { Thread.sleep(ScreenWire.PING_MS); runCatching { send(byteArrayOf(Down.PING)) } }
        }, "screen-ping").apply { isDaemon = true; start() }
        // While controlled, the phone stays awake (screenrecord stops on a sleeping display); a dark display stays dark.
        Thread({
            while (!s.isClosed) {
                Thread.sleep(15_000)
                if (!s.isClosed) { key(KeyEvent.KEYCODE_WAKEUP, false); if (dark) displayPower(false) }
            }
        }, "screen-awake").apply { isDaemon = true; start() }
        video(s)
    }

    private fun send(frame: ByteArray) = synchronized(this) { down.write(out, frame) }

    /** The least the bit rate is lowered to on a slow link. */
    private const val MIN_AUTO_BIT_RATE = 1_000_000

    /**
     * How far the video may trail the phone's screen before the backlog is dropped: measured to the client (what it
     * reports received), so a pause of the Wi-Fi passes without a restart (each restart stops the picture for a moment).
     */
    private const val MAX_BEHIND_NS = 1_000_000_000L

    /** The same for a client that does not report (older): only the queue here counts, with a small send buffer. */
    private const val MAX_QUEUED_NS = 400_000_000L

    private const val BIG_SEND_BUFFER = 512 * 1024

    /** The video frames on their way to the client. */
    private val inFlight = InFlight()

    /** After screenrecord starts, its first whole picture (large) may take this long to send before trailing counts. */
    private const val SETTLE_NS = 1_500_000_000L

    /** The end of screenrecord's stream, in video()'s queue. */
    private val END = ByteArray(0)

    /** When the video last fell behind (within 30 s): twice means the bit rate is too high for the link. */
    private val catchUps = ArrayList<Long>()

    private const val RESTORE = "/data/local/tmp/tether-screen-restore.sh"

    /**
     * The display at 60 Hz for the session: a 120 Hz phone otherwise has twice the frames to record and encode, which
     * heats it (the picture is no smoother on the other phone over Wi-Fi). The settings changed are written to
     * [RESTORE] first and put back at the end, or by the next session / the app's start after a crash.
     */
    private fun limitRefreshRate() {
        val keys = listOf("system" to "peak_refresh_rate", "system" to "min_refresh_rate", "secure" to "refresh_rate_mode")
        val now = keys.associateWith { (ns, k) -> sh("settings", "get", ns, k).trim() }
        val restore = now.entries.joinToString("\n") { (key, v) ->
            val (ns, k) = key
            if (v.isEmpty() || v == "null") "settings delete $ns $k" else "settings put $ns $k $v"
        }
        runCatching { java.io.File(RESTORE).writeText(restore + "\n") }.onFailure { log("refresh rate: not changed ($it)"); return }
        sh("settings", "put", "system", "peak_refresh_rate", "60.0")
        if (now["system" to "min_refresh_rate"].let { it != null && it != "null" && it.isNotEmpty() }) sh("settings", "put", "system", "min_refresh_rate", "60.0")
        // Samsung's own switch (0: standard 60 Hz).
        if (now["secure" to "refresh_rate_mode"].let { it != null && it != "null" && it.isNotEmpty() }) sh("settings", "put", "secure", "refresh_rate_mode", "0")
        log("refresh rate: 60 Hz for the session (was ${now.values.joinToString("/")})")
    }

    private fun restoreSettings() {
        val f = java.io.File(RESTORE)
        if (!f.exists()) return
        sh("sh", RESTORE)
        f.delete()
        log("refresh rate: put back")
    }

    private fun note(json: String) { runCatching { send(byteArrayOf(Down.NOTE) + json.toByteArray()) } }

    /**
     * The phone's display panel off or on, the system still running (so the picture goes on), as scrcpy does. First the
     * panel's own power mode (SurfaceControl): Android still takes the display as on, so touches keep working. Only
     * where that is not possible, the display manager (Android 15+), which on some phones takes touches away with the
     * light. The display is lit again the way it was darkened. False when this phone allows neither.
     */
    private fun displayPower(on: Boolean): Boolean {
        val how = if (on) darkBy ?: "panel" else darkBy
        if (how != "manager" && runCatching { panelPower(on) }.onFailure { log("display power (panel): ${it.cause ?: it}") }.isSuccess) {
            if (!on && darkBy != "panel") log("display dark: panel power mode")
            darkBy = if (on) null else "panel"; return true
        }
        if (android.os.Build.VERSION.SDK_INT >= 35 && runCatching { managerPower(on) }.onFailure { log("display power (display manager): ${it.cause ?: it}") }.getOrDefault(false)) {
            if (!on && darkBy != "manager") log("display dark: display manager (touch may not work while dark on this phone)")
            darkBy = if (on) null else "manager"; return true
        }
        return false
    }

    /** How the display was darkened ("panel" or "manager"), null while lit. */
    @Volatile private var darkBy: String? = null
    private var panelSet: java.lang.reflect.Method? = null
    private var panelTokens: List<android.os.IBinder>? = null

    private fun panelPower(on: Boolean) {
        val set = panelSet ?: Class.forName("android.view.SurfaceControl")
            .getMethod("setDisplayPowerMode", android.os.IBinder::class.java, Int::class.javaPrimitiveType).also { panelSet = it }
        val tokens = panelTokens ?: displayTokens(Class.forName("android.view.SurfaceControl")).also { panelTokens = it }
        check(tokens.isNotEmpty()) { "no display" }
        tokens.forEach { set.invoke(null, it, if (on) 2 else 0) }
    }

    private fun managerPower(on: Boolean): Boolean {
        val c = Class.forName("android.hardware.display.DisplayManagerGlobal")
        val dm = c.getMethod("getInstance").invoke(null)
        val r = runCatching { c.getMethod("requestDisplayPower", Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType).invoke(dm, 0, on) }
            .getOrElse { c.getMethod("requestDisplayPower", Int::class.javaPrimitiveType, Int::class.javaPrimitiveType).invoke(dm, 0, if (on) 2 else 1) }
        return r != false
    }

    /** The phone's physical displays (Android 14 moved them to DisplayControl, in services.jar). */
    private fun displayTokens(sc: Class<*>): List<android.os.IBinder> {
        val sdk = android.os.Build.VERSION.SDK_INT
        if (sdk >= 34) runCatching {
            val f = Class.forName("com.android.internal.os.ClassLoaderFactory")
            val create = f.getDeclaredMethod("createClassLoader", String::class.java, String::class.java, String::class.java,
                ClassLoader::class.java, Int::class.javaPrimitiveType, Boolean::class.javaPrimitiveType, String::class.java)
            val loader = create.invoke(null, "/system/framework/services.jar", null, null, ClassLoader.getSystemClassLoader(), 0, true, null) as ClassLoader
            val dc = loader.loadClass("com.android.server.display.DisplayControl")
            Runtime::class.java.getDeclaredMethod("loadLibrary0", Class::class.java, String::class.java).apply { isAccessible = true }
                .invoke(Runtime.getRuntime(), dc, "android_servers")
            val ids = dc.getMethod("getPhysicalDisplayIds").invoke(null) as LongArray
            val token = dc.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType)
            return ids.toList().mapNotNull { token.invoke(null, it) as? android.os.IBinder }
        }
        if (sdk >= 29) runCatching {
            val ids = sc.getMethod("getPhysicalDisplayIds").invoke(null) as LongArray
            val token = sc.getMethod("getPhysicalDisplayToken", Long::class.javaPrimitiveType)
            return ids.toList().mapNotNull { token.invoke(null, it) as? android.os.IBinder }
        }
        return listOfNotNull(runCatching { sc.getMethod("getBuiltInDisplay", Int::class.javaPrimitiveType).invoke(null, 0) as? android.os.IBinder }.getOrNull())
    }

    /**
     * Unlocks with a pattern, blind (the lock screen is hidden from capture): wakes the phone, swipes up, finds the
     * pattern grid in the screen's layout (`uiautomator dump`: accessibility sees the lock screen) and drags through
     * the dots like a finger.
     */
    private fun pattern(dots: String) {
        val (w, h) = screenSize()
        key(KeyEvent.KEYCODE_WAKEUP, false)
        Thread.sleep(400)
        drag(listOf(w / 2 to h * 85 / 100) + (1..8).map { w / 2 to h * (85 - it * 6) / 100 }, 15)
        Thread.sleep(900)
        val b = patternBounds ?: findPatternGrid()?.also { patternBounds = it }
        if (b == null) { log("pattern: no pattern grid on the lock screen"); note("""{"pattern":"not-found"}"""); return }
        drag(ScreenGeometry.patternPath(dots, b[0], b[1], b[2], b[3]), 12)
        log("pattern: drawn")
        note("""{"pattern":"drawn"}""")
    }

    /**
     * Types a lock screen's password as key presses, as a hardware keyboard would, then Enter. Not through Tether's
     * keyboard: a Samsung lock screen uses only its own keyboard, so text sent to Tether's never reached the box (the
     * screen woke, the swipe showed the password box, nothing was typed and it went dark again). A character no key
     * makes (another script) goes through Tether's keyboard as before. Runs on the command thread, so what the client
     * sends next waits until the password is in.
     */
    private fun password(text: String) {
        val map = runCatching { android.view.KeyCharacterMap.load(android.view.KeyCharacterMap.VIRTUAL_KEYBOARD) }.getOrNull()
        var byKeys = 0; var byKeyboard = 0
        for (ch in text) {
            val events = map?.getEvents(charArrayOf(ch))
            if (events.isNullOrEmpty()) {
                keyboard?.let { k -> runCatching { synchronized(k) { k.writeUTF(Up.Text(ch.toString()).encode()); k.flush() } } }
                byKeyboard++
            } else {
                for (e in events) {
                    val now = SystemClock.uptimeMillis()
                    inject(KeyEvent(now, now, e.action, e.keyCode, 0, e.metaState, -1, 0, 0, InputDevice.SOURCE_KEYBOARD))
                }
                byKeys++
            }
            Thread.sleep(40)
        }
        Thread.sleep(150)
        key(KeyEvent.KEYCODE_ENTER, false)
        log("password: ${text.length} characters typed (${byKeys} as keys, $byKeyboard through the keyboard), Enter")
    }

    /** The lock screen's pattern view (LockPatternView), from a dump of the screen's layout; null when there is none. */
    private fun findPatternGrid(): IntArray? {
        repeat(2) {
            sh("uiautomator", "dump", "/data/local/tmp/tether-ui.xml")
            val xml = runCatching { java.io.File("/data/local/tmp/tether-ui.xml").readText() }.getOrDefault("")
            runCatching { java.io.File("/data/local/tmp/tether-ui.xml").delete() }
            val m = Regex("""<node[^>]*?(?:LockPatternView|lockPatternView|pattern_view|patternView)[^>]*?bounds="\[(\d+),(\d+)\]\[(\d+),(\d+)\]"""")
                .find(xml)
            if (m != null) return m.groupValues.drop(1).map { it.toInt() }.toIntArray()
            Thread.sleep(500)
        }
        return null
    }

    /** A finger drag through [points], [stepMs] apart. */
    private fun drag(points: List<Pair<Int, Int>>, stepMs: Long) {
        if (points.isEmpty()) return
        val downAt = SystemClock.uptimeMillis()
        fun touch(action: Int, p: Pair<Int, Int>) {
            val e = MotionEvent.obtain(downAt, SystemClock.uptimeMillis(), action, p.first.toFloat(), p.second.toFloat(), 0)
            e.source = InputDevice.SOURCE_TOUCHSCREEN; inject(e); e.recycle()
        }
        touch(MotionEvent.ACTION_DOWN, points.first())
        for (p in points.drop(1)) { Thread.sleep(stepMs); touch(MotionEvent.ACTION_MOVE, p) }
        Thread.sleep(stepMs)
        touch(MotionEvent.ACTION_UP, points.last())
    }

    /**
     * screenrecord's H.264, one NAL unit per frame; restarted when it stops (3 minutes at most on older Android) and when
     * the client changes the quality (a new size is told first, so the client starts a new decoder).
     */
    private fun video(s: Socket) {
        val sessionAt = System.nanoTime()
        var smallBuffer = false
        var unlimited = true
        var empty = 0
        var sent: Pair<Int, Int>? = null
        val (w, h) = screenSize()
        while (!s.isClosed) {
            key(KeyEvent.KEYCODE_WAKEUP, false)
            if (dark) displayPower(false)
            val (vw, vh) = ScreenGeometry.video(w, h, maxW)
            if (sent != vw to vh) { send(Down.size(w, h, vw, vh)); sent = vw to vh }
            log("screen ${w}x$h, video ${vw}x$vh at $bitRate bit/s")
            val cmd = mutableListOf("screenrecord", "--output-format=h264", "--size", "${vw}x$vh", "--bit-rate", "$bitRate")
            if (unlimited) cmd += "--time-limit=0"
            cmd += "-"
            val p = ProcessBuilder(cmd).start().also { record = it }
            // Its messages, read (a full pipe would stall it) and kept in the log.
            Thread({ runCatching { p.errorStream.bufferedReader().forEachLine { l -> if (l.isNotBlank()) log("screenrecord: ${l.take(200)}") } } },
                "screen-record-err").apply { isDaemon = true; start() }
            log("screenrecord started (${if (unlimited) "no time limit" else "3-minute limit"})")
            var units = 0
            // screenrecord is read all the time, so it never waits on a full pipe and its encoder never queues
            // pictures; the units wait in this queue with the time they came, and are sent from here.
            val queue = java.util.concurrent.LinkedBlockingQueue<Pair<Long, ByteArray>>()
            // screenrecord ended on purpose (a new bit rate or quality) closes its output under the reader: that is the
            // end of its stream, not of the session.
            val src = object : java.io.FilterInputStream(p.inputStream) {
                override fun read(b: ByteArray, off: Int, len: Int) = try { super.read(b, off, len) } catch (_: java.io.IOException) { -1 }
                override fun available() = try { super.available() } catch (_: java.io.IOException) { 0 }
            }
            val reader = Thread({
                try { NalSplitter { nal -> queue.put(System.nanoTime() to nal) }.pump(src) } finally { queue.put(0L to END) }
            }, "screen-record-read").apply { isDaemon = true; start() }
            val startedAt = System.nanoTime()
            // How long sending waited for the network, per 3 s: mostly waiting means the link cannot carry this bit rate.
            var windowAt = startedAt; var waited = 0L
            while (true) {
                val (at, nal) = queue.take()
                if (nal === END) break
                val t = System.nanoTime()
                // A client that has not reported anything after a few seconds does not (an older one): the send buffer
                // is made small, so a backlog waits in the queue here, where its age is known.
                if (!inFlight.reported && !smallBuffer && t - sessionAt > 4_000_000_000L) {
                    smallBuffer = true
                    runCatching { s.sendBufferSize = (bitRate / 8 / 10).coerceIn(16 * 1024, 64 * 1024) }
                    log("the client does not report what it received: small send buffer")
                }
                val behind = maxOf(t - at, inFlight.oldest(t))
                // Fallen behind (fast changes on a slow link): the backlog is dropped and screenrecord starts afresh with
                // a whole picture, so the screen shown catches up with the phone instead of trailing it more and more.
                if (behind > (if (inFlight.reported) MAX_BEHIND_NS else MAX_QUEUED_NS) && t - startedAt > SETTLE_NS) {
                    log("behind by ${behind / 1_000_000} ms (${inFlight.waiting()} on the way): ${queue.size + 1} units dropped, picture started afresh")
                    catchUps.removeAll { t - it > 30_000_000_000L }
                    catchUps += t
                    if (catchUps.size >= 2 && bitRate > MIN_AUTO_BIT_RATE) {
                        bitRate = maxOf(MIN_AUTO_BIT_RATE, bitRate * 7 / 10)
                        catchUps.clear()
                        log("fell behind twice within 30 s: bit rate down to $bitRate")
                    }
                    runCatching { p.destroy() }
                    break
                }
                send(byteArrayOf(Down.VIDEO) + nal)
                inFlight.sent(at)
                val now = System.nanoTime()
                waited += now - t
                if (units++ == 0) log("first video unit sent")
                if (now - windowAt >= 3_000_000_000L) {
                    if (waited * 10 > (now - windowAt) * 4 && bitRate > MIN_AUTO_BIT_RATE) {
                        bitRate = maxOf(MIN_AUTO_BIT_RATE, bitRate * 6 / 10)
                        log("network slow (sending waited ${waited / 1_000_000} ms of ${(now - windowAt) / 1_000_000}): bit rate down to $bitRate")
                        runCatching { p.destroy() }
                        break
                    }
                    windowAt = now; waited = 0L
                }
            }
            runCatching { p.destroy() }
            reader.join(3000)
            p.destroy()
            log("screenrecord stopped after $units units (exit ${runCatching { p.waitFor() }.getOrNull()})")
            if (units > 0) { empty = 0; continue }
            // No video at all: older screenrecord refuses --time-limit=0; then give up after a few tries.
            if (++empty == 2) unlimited = false
            check(empty <= 4) { "screenrecord gave no video" }
            Thread.sleep(300)
        }
    }

    /** The client's commands, until the connection ends (which ends the session). */
    private fun commands(inp: DataInputStream, up: GcmFrames) {
        var downAt = 0L; var lastAt = 0L
        try {
            while (true) {
                when (val c = Up.parse(String(up.read(inp), Charsets.UTF_8)) ?: continue) {
                    is Up.Touch -> {
                        val now = SystemClock.uptimeMillis()
                        if (c.action == 'd') downAt = now
                        // The finger's own timing (the client's, since the down), not when the network delivered it:
                        // velocity, and so swipes and flings, come out as made, also when the network bunched them.
                        // Never backwards, and at most a second ahead (a gesture whose start came late).
                        val at = (if (c.action == 'd' || c.t < 0) now else minOf(now + 1000, downAt + c.t)).coerceAtLeast(if (c.action == 'd') now else lastAt)
                        lastAt = at
                        val action = when (c.action) { 'd' -> MotionEvent.ACTION_DOWN; 'm' -> MotionEvent.ACTION_MOVE; else -> MotionEvent.ACTION_UP }
                        val e = MotionEvent.obtain(downAt, at, action, c.x.toFloat(), c.y.toFloat(), 0)
                        e.source = InputDevice.SOURCE_TOUCHSCREEN
                        inject(e); e.recycle()
                        if (dark && action == MotionEvent.ACTION_UP) displayPower(false)
                    }
                    is Up.Key -> key(c.code, c.long)
                    is Up.Dark -> {
                        dark = c.on
                        val ok = displayPower(!c.on)
                        log("display ${if (c.on) "dark" else "lit"}: ${if (ok) "done" else "not possible on this phone"}")
                        note("""{"dark":${c.on},"ok":$ok,"how":"${darkBy ?: ""}"}""")
                    }
                    is Up.Quality -> {
                        maxW = c.maxW; bitRate = c.bitRate
                        log("quality: ${c.maxW} px wide at ${c.bitRate} bit/s")
                        // screenrecord ends; the video loop starts it again with the new quality.
                        runCatching { record?.destroy() }
                    }
                    is Up.Pattern -> Thread({ pattern(c.dots) }, "screen-pattern").apply { isDaemon = true; start() }
                    is Up.Password -> password(c.text)
                    is Up.Got -> inFlight.received(c.units)
                    Up.Ping -> {}
                    // Typing goes to Tether's keyboard, which writes into the focused box.
                    else -> keyboard?.let { k -> runCatching { synchronized(k) { k.writeUTF(c.encode()); k.flush() } } }
                }
            }
        } catch (t: Throwable) {
            log("connection ended: ${t.javaClass.simpleName}")
        } finally {
            runCatching { lan?.close() }
            runCatching { record?.destroy() }
        }
    }

    /**
     * Tether's keyboard on 127.0.0.1: it proves the token, then sends "F {json}" when a text box gets focus and "B" when
     * it loses it (passed on to the client), and receives the typing commands. A new connection replaces the old one.
     */
    private fun keyboardLink(port: Int, token: String) {
        val ss = ServerSocket(port, 4, InetAddress.getByName("127.0.0.1"))
        while (true) {
            val c = runCatching { ss.accept() }.getOrNull() ?: return
            Thread({
                try {
                    val inp = DataInputStream(c.getInputStream())
                    val o = DataOutputStream(c.getOutputStream())
                    if (inp.readUTF() != token) { c.close(); return@Thread }
                    keyboard = o
                    while (true) {
                        val m = inp.readUTF()
                        val f = when {
                            m.startsWith("F ") -> byteArrayOf(Down.FOCUS) + m.substring(2).toByteArray()
                            m == "B" -> byteArrayOf(Down.BLUR)
                            else -> null
                        }
                        if (f != null && ::out.isInitialized) runCatching { send(f) }
                    }
                } catch (_: Throwable) {
                } finally { runCatching { c.close() } }
            }, "screen-keyboard-conn").apply { isDaemon = true; start() }
        }
    }

    private fun key(code: Int, long: Boolean) {
        val now = SystemClock.uptimeMillis()
        inject(KeyEvent(now, now, KeyEvent.ACTION_DOWN, code, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD))
        if (long) {
            Thread.sleep(700)
            inject(KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_DOWN, code, 1, 0, -1, 0, KeyEvent.FLAG_LONG_PRESS, InputDevice.SOURCE_KEYBOARD))
        }
        inject(KeyEvent(now, SystemClock.uptimeMillis(), KeyEvent.ACTION_UP, code, 0, 0, -1, 0, 0, InputDevice.SOURCE_KEYBOARD))
    }

    /** InputManagerGlobal (Android 14+) or InputManager's injectInputEvent, asynchronous. */
    private val injector: (android.view.InputEvent) -> Unit by lazy {
        val (target, cls) = runCatching {
            val c = Class.forName("android.hardware.input.InputManagerGlobal"); c.getMethod("getInstance").invoke(null) to c
        }.getOrElse {
            val c = Class.forName("android.hardware.input.InputManager"); c.getMethod("getInstance").invoke(null) to c
        }
        val m = cls.getMethod("injectInputEvent", android.view.InputEvent::class.java, Int::class.javaPrimitiveType)
        val f: (android.view.InputEvent) -> Unit = { e -> m.invoke(target, e, 0) }
        f
    }

    private fun inject(e: android.view.InputEvent) { runCatching { injector(e) }.onFailure { log("inject: ${it.message}") } }

    private fun screenSize(): Pair<Int, Int> {
        val m = Regex("(?:Override|Physical) size: (\\d+)x(\\d+)").findAll(sh("wm", "size")).lastOrNull() ?: return 1080 to 2340
        return m.groupValues[1].toInt() to m.groupValues[2].toInt()
    }

    private fun sh(vararg cmd: String): String = runCatching {
        val p = ProcessBuilder(*cmd).redirectErrorStream(true).start()
        p.inputStream.bufferedReader().readText().also { p.waitFor() }
    }.getOrDefault("")

    private fun log(s: String) {
        System.err.println("${java.text.SimpleDateFormat("HH:mm:ss.SSS", java.util.Locale.US).format(java.util.Date())} $s")
        System.err.flush()
    }
}
