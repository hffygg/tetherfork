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
        /** The connection ended: null when closed here, [UNREACHABLE] when no address answered, else the reason. */
        fun onEnd(error: String?)
    }

    private val writer = Executors.newSingleThreadExecutor { Thread(it, "screen-send").apply { isDaemon = true } }
    @Volatile private var socket: Socket? = null
    @Volatile private var out: DataOutputStream? = null
    @Volatile private var up: GcmFrames? = null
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
            var pictured = false
            while (!closed) {
                val f = down.read(inp)
                when (f.firstOrNull()) {
                    Down.SIZE -> {
                        val (rw, rh, w, h) = Down.readSize(f).toList()
                        listener.onSize(rw, rh, w, h)
                        runCatching { codec?.stop(); codec?.release() }
                        val c = MediaCodec.createDecoderByType(MediaFormat.MIMETYPE_VIDEO_AVC).apply {
                            configure(MediaFormat.createVideoFormat(MediaFormat.MIMETYPE_VIDEO_AVC, w, h).apply {
                                setInteger(MediaFormat.KEY_LOW_LATENCY, 1)
                                setInteger(MediaFormat.KEY_PRIORITY, 0)
                                // Snapdragon's decoder otherwise holds up to 12 pictures back; other decoders ignore these.
                                setInteger("vendor.qti-ext-dec-low-latency.enable", 1)
                                setInteger("vendor.qti-ext-dec-picture-order.enable", 1)
                            }, surface, null, 0)
                            start()
                        }
                        codec = c
                        // Each decoded picture shown the moment it is ready, not when the next one arrives.
                        Thread({
                            val info = MediaCodec.BufferInfo()
                            try {
                                while (!closed) {
                                    val o = c.dequeueOutputBuffer(info, 20_000)
                                    if (o >= 0) {
                                        c.releaseOutputBuffer(o, true)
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
                        val i = c.dequeueInputBuffer(50_000)
                        if (i >= 0) {
                            c.getInputBuffer(i)!!.apply { clear(); put(nal) }
                            c.queueInputBuffer(i, 0, nal.size, System.nanoTime() / 1000, flags)
                        }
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
        }
    }

    companion object {
        const val UNREACHABLE = "unreachable"
        const val CONNECT_MS = 10_000L

        /** An offer's keys, or null when it is not one. */
        fun keysOf(o: JSONObject): ScreenKeys? = runCatching {
            ScreenKeys(ScreenWire.unhex(o.getString("key")), ScreenWire.unhex(o.getString("ivd")), ScreenWire.unhex(o.getString("ivu")))
        }.getOrNull()
    }
}
