package app.tether.client.screen

import app.tether.core.screen.ScreenWire
import org.json.JSONArray
import org.json.JSONObject
import java.net.ServerSocket
import java.net.Socket

/**
 * The client's side of dial-back: it listens on a port of its own and sends its addresses, that port and a one-time
 * token with the request (over the link, so only the Android phone learns the token). The phone's screen server then
 * connects out to it as well as waiting for it: on the Android phone's hotspot one direction can be blocked while the
 * other goes through. A connection counts only once it has sent the token; the key is proved after it as usual.
 */
class DialBack private constructor(private val server: ServerSocket, private val token: ByteArray) {
    val port: Int get() = server.localPort

    /** The request's fields: `back` (addresses), `bport`, `btok`. */
    fun fields(addrs: List<String>): JSONObject =
        JSONObject().put("back", JSONArray(addrs)).put("bport", port).put("btok", ScreenWire.hex(token))

    /** The next connection that sends the token, or null once closed. Blocks. */
    fun next(): Socket? {
        while (!server.isClosed) {
            val c = runCatching { server.accept() }.getOrNull() ?: return null
            val ok = runCatching {
                c.soTimeout = 3000
                val got = ByteArray(token.size).also { java.io.DataInputStream(c.getInputStream()).readFully(it) }
                c.soTimeout = 0
                got.contentEquals(token)
            }.getOrDefault(false)
            if (ok) return c
            runCatching { c.close() }
        }
        return null
    }

    fun close() { runCatching { server.close() } }

    companion object {
        /** Listening on any free port, or null (then the session goes without dial-back). */
        fun open(): DialBack? = runCatching { DialBack(ServerSocket(0, 4), ScreenWire.random(16)) }.getOrNull()
    }
}
