package app.tether.client.screen

import android.media.MediaCodec
import android.media.MediaFormat
import android.view.Surface
import app.tether.core.screen.Down
import app.tether.core.screen.GcmFrames
import app.tether.core.screen.NalSplitter
import app.tether.core.screen.ScreenAuth
import app.tether.core.screen.ScreenKeys
import app.tether.core.screen.ScreenWire
import app.tether.core.screen.Up
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.BufferedOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetSocketAddress
import java.net.Socket
import java.util.concurrent.Executors

/**
 * The remote screen's connection on the Android client (docs/REMOTE-SCREEN.md): connects to the Android phone's
 * screen server on the local network (the first of its addresses that answers), proves the one-time key, decodes the
 * screen with the hardware decoder straight onto [surface], and sends touches, keys and typing back. Callbacks run on
 * this connection's thread; the screen posts them to its own.
 */
class ScreenConnection(
    private val addrs: List<String>,
    private val port: Int,
    private val keys: ScreenKeys,
    private val surface: Surface,
    private val listener: Listener,
    /** Ties a socket to the network that has [String] (the address) on it, before it connects; see [LocalNets]. */
    private val bind: (Socket, String) -> Unit = { _, _ -> },
    /** The phone's server may also connect to us ([DialBack]); null: only we connect. */
    private val back: DialBack? = null,
) {
    interface Listener {
        /** The phone's screen [realW]×[realH], the video [w]×[h]. */
        fun onSize(realW: Int, realH: Int, w: Int, h: Int)
        /** A text box on the phone got focus: its EditorInfo inputType and imeOptions. */
        fun onFocus(type: Int, action: Int)
        fun onBlur()
        /** Connected to [addr]; the key proof follows. */
        fun onConnected(addr: String) {}
        /** The first decoded picture is on the surface. */
        fun onPicture() {}
        /** What a command did on the phone (Down.NOTE): `{dark, ok}` or `{pattern}`. */
        fun onNote(note: JSONObject) {}
        /** The decoder's figures, once the connection is over (after [onEnd]), also when closed here. */
        fun onStats(stats: Stats) {}
        /** The connection ended: null when closed here, [UNREACHABLE] when no address answered, else the reason. */
        fun onEnd(error: String?)
    }

    private val writer = Executors.newSingleThreadExecutor { Thread(it, "screen-send").apply { isDaemon = true } }
    @Volatile private var socket: Socket? = null
    @Volatile private var out: DataOutputStream? = null
    @Volatile private var up: GcmFrames? = null
    /** Video frames received in this session. */
    @Volatile private var got = 0L
    @Volatile private var closed = false

    fun start() = Thread({ run() }, "screen-connection").apply { isDaemon = true; start() }

    fun send(u: Up) {
        if (closed) return
        writer.execute { runCatching { val o = out ?: return@runCatching; up?.write(o, u.encode().toByteArray()) } }
    }

    fun close() {
        closed = true
        back?.close()
        runCatching { socket?.close() }
        writer.shutdown()
    }

    /** The decoder's figures, for the journal at the end: whether the picture fell behind here, not on the network. */
    class Stats {
        @Volatile var inp = 0L; @Volatile var out = 0L; @Volatile var maxBehind = 0L
        @Volatile var waitNs = 0L; @Volatile var dropped = 0; @Volatile var skipped = 0L
        override fun toString() = "decoder: $inp units in, $out pictures out, at most ${maxBehind} behind, " +
            "waited ${waitNs / 1_000_000} ms for its input, $dropped dropped, $skipped stale pictures not shown"
    }
    val stats = Stats()

    /**
     * The hardware decoder, set for the least delay: low latency, real-time priority, its clocks at the top (a decoder
     * told nothing of the frame rate may run slowly and queue the pictures), and Snapdragon's own switches (it
     * otherwise holds up to 12 pictures back). A decoder that refuses those gets the plain format.
     */
    private fun decoder(w: Int, h: Int): MediaCodec {
        fun format(fast: Boolean) = MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
            setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
            setInteger(MediaFormat.KEY_PRIORITY, 0)
            if (fast) {
                setInteger(MediaFormat.KEY_FRAME_RATE, 60)
                setInteger(MediaFormat.KEY_OPERATING_RATE, Short.MAX_VALUE.toInt())
            }
            setInteger("vendor.qti-ext-dec-low-latency.enable", 1)
            setInteger("vendor.qti-ext-dec-picture-order.enable", 1)
        }
        for (fast in listOf(true, false)) {
            val c = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC)
            try { c.configure(format(fast), surface, null, 0); c.start(); return c } catch (t: Throwable) {
                runCatching { c.release() }
                if (!fast) throw t
            }
        }
        error("no decoder")
    }

    /** Why the last attempt to an address failed, for the journal when none worked. */
    @Volatile var lastError: String? = null; private set

    /**
     * The first connection either way, for up to [CONNECT_MS]: ours to each address in turn (the phone answers once its
     * server listens; an address of another network fails with a timeout, a refused one at once), or the phone's to us
     * (dial-back). The other is dropped.
     */
    private fun connect(): Socket? {
        val got = java.util.concurrent.LinkedBlockingQueue<Pair<Socket, String>>()
        val done = java.util.concurrent.atomic.AtomicBoolean(false)
        back?.let { b ->
            Thread({ b.next()?.let { c -> if (done.get()) runCatching { c.close() } else got.offer(c to "dial-back from ${c.inetAddress?.hostAddress}") } },
                "screen-back").apply { isDaemon = true; start() }
        }
        Thread({
            val until = System.currentTimeMillis() + CONNECT_MS
            while (!closed && !done.get() && System.currentTimeMillis() < until) {
                for (a in addrs) {
                    if (closed || done.get()) return@Thread
                    // The address outside apply: inside it, `port` would be the unconnected Socket's own (0).
                    val target = InetSocketAddress(a, port)
                    val r = runCatching { Socket().also { bind(it, a) }.apply { connect(target, 2500); tcpNoDelay = true } }
                    r.getOrNull()?.let { s -> if (done.get()) runCatching { s.close() } else got.offer(s to a); return@Thread }
                    lastError = "$a: ${r.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }}"
                }
                Thread.sleep(400)
            }
        }, "screen-out").apply { isDaemon = true; start() }
        val first = runCatching { got.poll(CONNECT_MS + 1000, java.util.concurrent.TimeUnit.MILLISECONDS) }.getOrNull()
        done.set(true)
        back?.close()
        generateSequence { got.poll() }.forEach { runCatching { it.first.close() } }
        if (first == null || closed) { first?.first?.let { runCatching { it.close() } }; return null }
        first.first.tcpNoDelay = true
        listener.onConnected(first.second)
        return first.first
    }

    private fun run() {
        var codec: MediaCodec? = null
        try {
            val s = connect() ?: run { if (!closed) listener.onEnd(UNREACHABLE); return }
            socket = s
            val inp = DataInputStream(BufferedInputStream(s.getInputStream(), 64 * 1024))
            val raw = s.getOutputStream()
            val challenge = ByteArray(ScreenAuth.CHALLENGE).also { inp.readFully(it) }
            raw.write(ScreenAuth.proof(keys.key, challenge)); raw.flush()
            out = DataOutputStream(BufferedOutputStream(raw))
            up = GcmFrames(keys.key, keys.ivUp)
            // A phone that vanished sends no pings: the session ends instead of waiting for ever.
            s.soTimeout = ScreenWire.SILENT_MS
            Thread({ while (!closed && !s.isClosed) { Thread.sleep(ScreenWire.PING_MS); send(Up.Ping) } }, "screen-ping")
                .apply { isDaemon = true; start() }
            val down = GcmFrames(keys.key, keys.ivDown)
            // What arrived, told to the phone about ten times a second (also the last frames before the screen goes
            // still): it knows how far the picture trails, including what still waits in the network.
            Thread({
                var told = 0L
                while (!closed && !s.isClosed) {
                    Thread.sleep(REPORT_MS)
                    val n = got
                    if (n != told) { told = n; send(Up.Got(n)) }
                }
            }, "screen-report").apply { isDaemon = true; start() }
            while (!closed) {
                val f = down.read(inp)
                if (f.firstOrNull() == Down.VIDEO) got++
                when (f.firstOrNull()) {
                    Down.SIZE -> {
                        val (rw, rh, w, h) = Down.readSize(f).toList()
                        listener.onSize(rw, rh, w, h)
                        runCatching { codec?.stop(); codec?.release() }
                        val c = decoder(w, h)
                        codec = c
                        // Each decoded picture shown the moment it is ready; when several are ready at once (the
                        // video came in a burst) only the newest is shown, so the screen does not play out the backlog.
                        Thread({
                            val info = MediaCodec.BufferInfo()
                            val newest = NewestPicture()
                            // Told for the first picture of every decoder, not only of the session: a new size (the
                            // quality changed, the phone turned) is waited for afresh, so its first picture ends the wait.
                            var pictured = false
                            try {
                                while (!closed) {
                                    val o = c.dequeueOutputBuffer(info, if (newest.held >= 0) 0 else 20_000)
                                    if (o >= 0) {
                                        stats.out++
                                        newest.ready(o).takeIf { it >= 0 }?.let { c.releaseOutputBuffer(it, false); stats.skipped++ }
                                    } else newest.show().takeIf { it >= 0 }?.let {
                                        c.releaseOutputBuffer(it, true)
                                        if (!pictured) { pictured = true; listener.onPicture() }
                                    }
                                }
                            } catch (_: Throwable) { /* the decoder was stopped: a new one, or the end */ }
                        }, "screen-display").apply { isDaemon = true; start() }
                    }
                    Down.VIDEO -> codec?.let { c ->
                        val nal = f.copyOfRange(1, f.size)
                        val type = NalSplitter.type(nal)
                        val flags = if (type == 7 || type == 8) MediaCodec.BUFFER_FLAG_CODEC_CONFIG else 0
                        // Waited for rather than dropped: a dropped unit spoils every picture until the next key frame.
                        val t0 = System.nanoTime()
                        var i = -1
                        while (!closed && i < 0 && System.nanoTime() - t0 < INPUT_WAIT_NS) i = c.dequeueInputBuffer(20_000)
                        stats.waitNs += System.nanoTime() - t0
                        if (i >= 0) {
                            c.getInputBuffer(i)!!.apply { clear(); put(nal) }
                            c.queueInputBuffer(i, 0, nal.size, System.nanoTime() / 1000, flags)
                            if (flags == 0) { stats.inp++; stats.maxBehind = maxOf(stats.maxBehind, stats.inp - stats.out) }
                        } else stats.dropped++
                    }
                    Down.FOCUS -> runCatching { JSONObject(String(f, 1, f.size - 1)) }.getOrNull()?.let { listener.onFocus(it.optInt("type"), it.optInt("action")) }
                    Down.BLUR -> listener.onBlur()
                    Down.NOTE -> runCatching { JSONObject(String(f, 1, f.size - 1)) }.getOrNull()?.let(listener::onNote)
                }
            }
            listener.onEnd(null)
        } catch (t: Throwable) {
            listener.onEnd(if (closed) null else t.message ?: t.javaClass.simpleName)
        } finally {
            runCatching { codec?.stop() }; runCatching { codec?.release() }
            runCatching { socket?.close() }
            if (stats.inp > 0) runCatching { listener.onStats(stats) }
        }
    }

    companion object {
        const val UNREACHABLE = "unreachable"
        const val CONNECT_MS = 10_000L
        private const val INPUT_WAIT_NS = 1_000_000_000L
        private const val REPORT_MS = 100L

        /** An offer's keys, or null when it is not one. */
        fun keysOf(o: JSONObject): ScreenKeys? = runCatching {
            ScreenKeys(ScreenWire.unhex(o.getString("key")), ScreenWire.unhex(o.getString("ivd")), ScreenWire.unhex(o.getString("ivu")))
        }.getOrNull()
    }
}
