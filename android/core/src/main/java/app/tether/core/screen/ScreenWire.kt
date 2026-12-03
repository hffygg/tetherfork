package app.tether.core.screen

import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream
import java.io.InputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.SecretKeySpec

/**
 * The remote screen (extension `x.tether.screen`, docs/REMOTE-SCREEN.md): what the Android phone's screen server and
 * the Android client say on their own connection over the local network. Tether's link is not involved beyond the
 * extension's two messages that set it up (the address and a one-time key); calls, texts and the link's protocol do
 * not change.
 *
 * The connection, once open:
 * 1. The server sends a 16-byte random challenge in clear; the client answers with the first 16 bytes of
 *    HMAC-SHA256(key, "tether-screen" + challenge) ([ScreenAuth]). Anything else closes it.
 * 2. From then on every frame is AES-GCM sealed with the session key ([GcmFrames]): a frame that was changed, replayed,
 *    reordered or dropped fails to open and ends the session.
 * 3. Down (server → client) frames start with a type byte ([Down]); up (client → server) frames are one command line
 *    each ([Up]).
 */
object ScreenWire {
    const val EXTENSION = "x.tether.screen"
    /** Each side sends a ping this often (ms); nothing heard for [SILENT_MS] ends the session (a vanished phone). */
    const val PING_MS = 5_000L
    const val SILENT_MS = 20_000
    /** Client → phone, a request: `{w?, bitrate?}`. Answered with [OFFER]. */
    const val START = "$EXTENSION.start"
    /**
     * Phone → client, the answer to [START]: `{addrs:[ip…], port, key, ivd, ivu}` (hex), valid for one connection, or
     * `{err}` with a code of [Refused] (an extension never sends the core `error`).
     */
    const val OFFER = "$EXTENSION.offer"
    /** Client → phone: the viewer closed (the server also stops when the connection or the link ends). */
    const val STOP = "$EXTENSION.stop"

    /** `error.code` of a refused [START]. */
    object Refused {
        /** "Remote screen" is off in the Android phone's settings (the default). */
        const val OFF = "off"
        /** The Android phone's debugging connection (the helper's) is not set up or not reachable. */
        const val NO_ADB = "no-adb"
        /** The Android phone has no local network address (Wi-Fi and hotspot off, no VPN). */
        const val NO_NETWORK = "no-network"
        /** The screen server did not start. */
        const val FAILED = "failed"
    }

    /** Status field `status.ext["x.tether.screen"]`: `{on, addrs:[{ip, prefix}]}`. */
    const val STATUS_ON = "on"
    const val STATUS_ADDRS = "addrs"

    const val KEY_BYTES = 16
    const val IV_BYTES = 4

    fun hex(b: ByteArray): String = b.joinToString("") { "%02x".format(it) }
    fun unhex(s: String): ByteArray {
        require(s.length % 2 == 0 && s.all { it in '0'..'9' || it in 'a'..'f' }) { "bad hex" }
        return ByteArray(s.length / 2) { s.substring(it * 2, it * 2 + 2).toInt(16).toByte() }
    }

    fun random(n: Int): ByteArray = ByteArray(n).also { SecureRandom().nextBytes(it) }
}

/** The session's keys: one AES key, one 4-byte nonce prefix per direction. */
class ScreenKeys(val key: ByteArray, val ivDown: ByteArray, val ivUp: ByteArray) {
    init {
        require(key.size == ScreenWire.KEY_BYTES && ivDown.size == ScreenWire.IV_BYTES && ivUp.size == ScreenWire.IV_BYTES)
        require(!ivDown.contentEquals(ivUp)) { "the two directions need different nonce prefixes" }
    }

    companion object {
        fun fresh(): ScreenKeys {
            val down = ScreenWire.random(ScreenWire.IV_BYTES)
            var up = ScreenWire.random(ScreenWire.IV_BYTES)
            while (up.contentEquals(down)) up = ScreenWire.random(ScreenWire.IV_BYTES)
            return ScreenKeys(ScreenWire.random(ScreenWire.KEY_BYTES), down, up)
        }
    }
}

/** Step 1 of the connection: proof that the client holds the key, without sending it or anything replayable. */
object ScreenAuth {
    const val CHALLENGE = 16
    const val PROOF = 16
    private val LABEL = "tether-screen".toByteArray()

    fun proof(key: ByteArray, challenge: ByteArray): ByteArray =
        Mac.getInstance("HmacSHA256").apply { init(SecretKeySpec(key, "HmacSHA256")) }.run {
            update(LABEL); doFinal(challenge)
        }.copyOf(PROOF)

    fun check(key: ByteArray, challenge: ByteArray, got: ByteArray): Boolean = MessageDigest.isEqual(proof(key, challenge), got)
}

/**
 * Sealed frames of one direction: AES-GCM with a 12-byte nonce (the direction's 4-byte prefix + an 8-byte counter), so
 * a frame that was changed, replayed, reordered or dropped does not open. Wire: [int length][ciphertext + 16-byte tag].
 */
class GcmFrames(key: ByteArray, private val prefix: ByteArray) {
    private val k = SecretKeySpec(key, "AES")
    private var sent = 0L
    private var got = 0L

    private fun nonce(n: Long) = ByteBuffer.allocate(12).put(prefix, 0, 4).putLong(n).array()
    private fun cipher(mode: Int, n: Long) = Cipher.getInstance("AES/GCM/NoPadding").apply { init(mode, k, GCMParameterSpec(128, nonce(n))) }

    @Synchronized fun write(out: DataOutputStream, data: ByteArray, off: Int = 0, len: Int = data.size) {
        val c = cipher(Cipher.ENCRYPT_MODE, sent++).doFinal(data, off, len)
        out.writeInt(c.size); out.write(c); out.flush()
    }

    /** One frame's plaintext; throws (AEADBadTagException, EOFException…) when the connection is not trustworthy. */
    fun read(inp: DataInputStream): ByteArray {
        val len = inp.readInt()
        require(len in 16..MAX_FRAME) { "bad frame length $len" }
        val c = ByteArray(len).also { inp.readFully(it) }
        return cipher(Cipher.DECRYPT_MODE, got++).doFinal(c)
    }

    companion object { const val MAX_FRAME = 8 shl 20 }
}

/** Down frames (server → client): the first byte says what follows. */
object Down {
    /** One H.264 NAL unit with its 4-byte start code. */
    const val VIDEO: Byte = 0
    /** The screen: four ints, the real width and height, the video's width and height. */
    const val SIZE: Byte = 1
    /** A text box got focus on the phone: UTF-8 JSON `{type, action}` (EditorInfo's inputType and imeOptions). */
    const val FOCUS: Byte = 2
    /** The text box lost focus. */
    const val BLUR: Byte = 3
    /**
     * What a command did, UTF-8 JSON: `{dark: bool, ok: bool}` after [Up.Dark] (ok false: this phone's display could
     * not be turned off), `{pattern: "drawn" | "not-found"}` after [Up.Pattern].
     */
    const val NOTE: Byte = 4
    /** Nothing: sent every [ScreenWire.PING_MS] so the client can tell a quiet screen from a phone that is gone. */
    const val PING: Byte = 5

    fun size(realW: Int, realH: Int, w: Int, h: Int): ByteArray =
        ByteBuffer.allocate(17).put(SIZE).putInt(realW).putInt(realH).putInt(w).putInt(h).array()

    fun readSize(f: ByteArray): IntArray = ByteBuffer.wrap(f, 1, 16).let { intArrayOf(it.int, it.int, it.int, it.int) }
}

/**
 * Up commands (client → server), one per frame, a letter, a space, its arguments:
 * `d x y [t]` / `m x y [t]` / `u x y [t]` touch down / move / up (the phone's real pixels; t the ms since the down on
 * the client's clock, so the phone sees the finger's real speed whatever the network did to the timing); `k code` a key (KeyEvent code), `l code`
 * a long press; typing into the focused text box: `t text` insert, `c text` composing text, `f` finish composing,
 * `x before after` delete around the cursor, `a` the box's action (Go, Send, Done…); `p 1` / `p 0` the phone's display
 * dark / lit (the picture goes on), `q width bitrate` the picture's quality, `g dots` unlock with a pattern (the dots 1-9,
 * row by row from the top left), `w text` unlock with a password: typed as key presses and Enter, not through a keyboard
 * app (a Samsung lock screen takes no other keyboard than its own, so text sent to Tether's went nowhere), `r n` how many video frames have arrived so far (sent about ten times a second, so
 * the phone knows how far the picture shown trails its screen, also what still waits in the network).
 */
sealed class Up {
    /** [t]: ms since the gesture's down on the client's clock (the finger's real timing), -1 when not known. */
    data class Touch(val action: Char, val x: Int, val y: Int, val t: Long = -1) : Up()
    data class Key(val code: Int, val long: Boolean) : Up()
    data class Text(val text: String) : Up()
    data class Composing(val text: String) : Up()
    object FinishComposing : Up()
    data class Delete(val before: Int, val after: Int) : Up()
    object Action : Up()
    data class Dark(val on: Boolean) : Up()
    data class Quality(val maxW: Int, val bitRate: Int) : Up()
    data class Pattern(val dots: String) : Up()
    /** A lock screen's password, typed as key presses then Enter (see the class comment). */
    data class Password(val text: String) : Up()
    /** How many [Down.VIDEO] frames the client has received in this session. */
    data class Got(val units: Long) : Up()
    /** Nothing: sent every [ScreenWire.PING_MS] so the phone can tell an idle viewer from one that is gone. */
    object Ping : Up()

    fun encode(): String = when (this) {
        is Touch -> if (t >= 0) "$action $x $y $t" else "$action $x $y"
        is Key -> "${if (long) 'l' else 'k'} $code"
        is Text -> "t $text"
        is Composing -> "c $text"
        FinishComposing -> "f"
        is Delete -> "x $before $after"
        Action -> "a"
        is Dark -> "p ${if (on) 1 else 0}"
        is Quality -> "q $maxW $bitRate"
        is Pattern -> "g $dots"
        is Password -> "w $text"
        is Got -> "r $units"
        Ping -> "z"
    }

    companion object {
        /** A command, or null for anything malformed (ignored, never run). Text may hold any characters, newlines too. */
        fun parse(s: String): Up? {
            if (s.isEmpty()) return null
            val c = s[0]
            val a = if (s.length > 2 && s[1] == ' ') s.substring(2) else ""
            fun ints(n: Int) = a.split(' ').takeIf { it.size == n }?.map { it.toIntOrNull() ?: return null }
            return when (c) {
                'd', 'm', 'u' -> (ints(3) ?: ints(2))?.let { v ->
                    val t = v.getOrNull(2)?.toLong() ?: -1L
                    if (v[0] >= 0 && v[1] >= 0 && t >= -1) Touch(c, v[0], v[1], t) else null
                }
                'k', 'l' -> ints(1)?.let { (k) -> if (k in 1..400) Key(k, c == 'l') else null }
                't' -> if (s.length > 2) Text(a) else null
                'c' -> Composing(a)
                'f' -> FinishComposing.takeIf { s.length == 1 }
                'x' -> ints(2)?.let { (b, af) -> if (b in 0..10_000 && af in 0..10_000) Delete(b, af) else null }
                'a' -> Action.takeIf { s.length == 1 }
                'p' -> when (a) { "1" -> Dark(true); "0" -> Dark(false); else -> null }
                'q' -> ints(2)?.let { (w, r) -> if (w in 360..2160 && r in 500_000..20_000_000) Quality(w, r) else null }
                'g' -> Pattern(a).takeIf { ScreenGeometry.validPattern(a) }
                'w' -> if (a.length in 1..256 && '\n' !in a) Password(a) else null
                'z' -> Ping.takeIf { s.length == 1 }
                'r' -> a.toLongOrNull()?.takeIf { it >= 0 }?.let(::Got)
                else -> null
            }
        }
    }
}

/** Splits an Annex-B H.264 stream (screenrecord's output) into NAL units, each emitted with a 4-byte start code. */
class NalSplitter(private val emit: (ByteArray) -> Unit) {
    private val buf = ByteArrayOutputStream(64 * 1024)
    private var zeros = 0
    private var started = false

    fun feed(chunk: ByteArray, n: Int = chunk.size) {
        for (i in 0 until n) {
            val b = chunk[i].toInt() and 0xff
            if (b == 1 && zeros >= 2) {
                // The start code's zeros are already in the buffer: cut them off the previous unit.
                flush(if (started) zeros else 0)
                started = true; zeros = 0
                continue
            }
            zeros = if (b == 0) zeros + 1 else 0
            if (started) buf.write(b)
        }
    }

    /** The last unit, once the stream ended. */
    fun end() = flush(0)

    private fun flush(drop: Int) {
        val bytes = buf.toByteArray()
        if (started && bytes.size > drop) emit(START + bytes.copyOf(bytes.size - drop))
        buf.reset()
    }

    /**
     * The unit read so far, at once, when the stream pauses. A unit normally ends only where the next one starts, but
     * screenrecord writes a picture only when the screen changes: without this, each change would show only with the
     * next one. Zeros at the end may begin the next start code: kept for it.
     */
    fun idle() {
        if (!started) return
        val bytes = buf.toByteArray()
        if (bytes.size > zeros) emit(START + bytes.copyOf(bytes.size - zeros))
        buf.reset()
        repeat(zeros) { buf.write(0) }
    }

    /** Units from [inp] until it ends; a unit goes out once the stream has paused for [quietMs] after it. */
    fun pump(inp: InputStream, quietMs: Long = 2) {
        val chunk = ByteArray(64 * 1024)
        while (true) {
            val n = inp.read(chunk); if (n < 0) break
            feed(chunk, n)
            // A picture is written in one go: a short pause in the stream is its end.
            if (inp.available() == 0) { Thread.sleep(quietMs); if (inp.available() == 0) idle() }
        }
        end()
    }

    companion object {
        private val START = byteArrayOf(0, 0, 0, 1)
        /** The NAL type of a unit [emit] gave (7 SPS, 8 PPS, 5 IDR…). */
        fun type(nal: ByteArray): Int = if (nal.size > 4) nal[4].toInt() and 0x1f else -1
    }
}

/** Sizes and coordinates, the same on both sides. */
object ScreenGeometry {
    /** A pattern: 4 to 9 of the dots 1-9, none twice. */
    fun validPattern(dots: String): Boolean =
        dots.length in 4..9 && dots.all { it in '1'..'9' } && dots.toSet().size == dots.length

    /**
     * Where a pattern's finger goes on the lock screen's pattern grid (its view's bounds [l],[t],[r],[b]): the dots'
     * centres in order, with [steps] points between each two, so the drag passes over every dot like a finger would.
     */
    fun patternPath(dots: String, l: Int, t: Int, r: Int, b: Int, steps: Int = 6): List<Pair<Int, Int>> {
        fun centre(d: Char): Pair<Int, Int> {
            val i = d - '1'
            return l + (r - l) * (2 * (i % 3) + 1) / 6 to t + (b - t) * (2 * (i / 3) + 1) / 6
        }
        val pts = dots.map(::centre)
        val path = ArrayList<Pair<Int, Int>>()
        for (k in pts.indices) {
            if (k > 0) {
                val (x0, y0) = pts[k - 1]; val (x1, y1) = pts[k]
                for (s in 1 until steps) path += x0 + (x1 - x0) * s / steps to y0 + (y1 - y0) * s / steps
            }
            path += pts[k]
        }
        return path
    }

    /** The video's size for a screen [w]×[h] at most [maxW] wide: multiples of 16 (what encoders take), aspect kept. */
    fun video(w: Int, h: Int, maxW: Int): Pair<Int, Int> {
        val vw = (minOf(maxW, w) / 16 * 16).coerceAtLeast(16)
        val vh = ((h.toLong() * vw / w).toInt() / 16 * 16).coerceAtLeast(16)
        return vw to vh
    }

    /**
     * A touch at ([x], [y]) in a view [viewW]×[viewH] showing the phone's [realW]×[realH] screen letterboxed (fit, centred):
     * the phone's pixel, or null outside the picture.
     */
    fun toPhone(x: Float, y: Float, viewW: Int, viewH: Int, realW: Int, realH: Int, clamp: Boolean = false): Pair<Int, Int>? {
        if (viewW <= 0 || viewH <= 0 || realW <= 0 || realH <= 0) return null
        val scale = minOf(viewW.toFloat() / realW, viewH.toFloat() / realH)
        val pw = realW * scale; val ph = realH * scale
        val left = (viewW - pw) / 2; val top = (viewH - ph) / 2
        val px = (x - left) / scale; val py = (y - top) / scale
        // A finger that slides off the picture goes on at its edge (a gesture must end where it can), with [clamp].
        if (clamp) return px.toInt().coerceIn(0, realW - 1) to py.toInt().coerceIn(0, realH - 1)
        if (px < 0 || py < 0 || px >= realW || py >= realH) return null
        return px.toInt() to py.toInt()
    }
}

/**
 * The video frames sent and not yet reported received ([Up.Got]), with when each came from the screen: the oldest one's
 * age is how far the picture shown trails the phone, whatever waits in the socket or the network. Until the client
 * reports (an older client never does) it says nothing. Thread-safe; it keeps at most [cap] frames.
 */
class InFlight(private val cap: Int = 4096) {
    private val at = ArrayDeque<Long>()
    private var sent = 0L

    /** Whether the client reports what it received. */
    @Volatile var reported = false
        private set

    @Synchronized fun sent(capturedAt: Long) {
        at.addLast(capturedAt); sent++
        if (at.size > cap) at.removeFirst()
    }

    /** The client has received [units] frames in all. */
    @Synchronized fun received(units: Long) {
        reported = true
        var n = units - (sent - at.size)
        while (n-- > 0 && at.isNotEmpty()) at.removeFirst()
    }

    @Synchronized fun waiting(): Int = at.size

    /** How long the oldest frame not yet received has been on its way (ns, against [now]); 0 when none or not reported. */
    @Synchronized fun oldest(now: Long): Long = if (!reported) 0 else at.firstOrNull()?.let { now - it } ?: 0
}
