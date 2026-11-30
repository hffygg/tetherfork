package app.tether.client

import android.view.Surface
import app.tether.client.screen.ScreenConnection
import app.tether.core.screen.Down
import app.tether.core.screen.GcmFrames
import app.tether.core.screen.ScreenAuth
import app.tether.core.screen.ScreenKeys
import app.tether.core.screen.ScreenWire
import app.tether.core.screen.Up
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.ServerSocket
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/**
 * The client's remote-screen connection against a server on this machine that speaks as the Android phone's does:
 * the key proof, sealed frames both ways, focus and typing (Persian included). A wrong key gets nothing.
 */
class ScreenConnectionTest {
    private class Events : ScreenConnection.Listener {
        val focus = CountDownLatch(1); val blur = CountDownLatch(1); val end = CountDownLatch(1)
        @Volatile var focusType = -1; @Volatile var error: String? = "none"
        override fun onSize(realW: Int, realH: Int, w: Int, h: Int) {}
        override fun onFocus(type: Int, action: Int) { focusType = type; focus.countDown() }
        override fun onBlur() { blur.countDown() }
        override fun onEnd(error: String?) { this.error = error; end.countDown() }
    }

    /** Held for the whole test: an unreferenced ServerSocket may be collected, and closed, before the client connects. */
    private val servers = ArrayList<ServerSocket>()

    @org.junit.After fun closeServers() = servers.forEach { runCatching { it.close() } }

    /** One connection: proof, then FOCUS and BLUR down, and the first command up. */
    private fun server(keys: ScreenKeys, got: Array<String?>, proofOk: BooleanArray): ServerSocket {
        val ss = ServerSocket(0, 50, InetAddress.getByName("127.0.0.1")).also { servers += it }
        Thread {
            runCatching { ss.accept() }.getOrNull()?.use { c ->
                val inp = DataInputStream(c.getInputStream()); val out = DataOutputStream(c.getOutputStream())
                val challenge = ScreenWire.random(ScreenAuth.CHALLENGE)
                out.write(challenge); out.flush()
                val proof = ByteArray(ScreenAuth.PROOF).also { inp.readFully(it) }
                proofOk[0] = ScreenAuth.check(keys.key, challenge, proof)
                if (!proofOk[0]) return@use
                val down = GcmFrames(keys.key, keys.ivDown); val up = GcmFrames(keys.key, keys.ivUp)
                down.write(out, byteArrayOf(Down.FOCUS) + """{"type":1,"action":3}""".toByteArray())
                got[0] = String(up.read(inp))
                down.write(out, byteArrayOf(Down.BLUR))
                Thread.sleep(200)
            }
        }.start()
        return ss
    }

    @Test fun focusTypingAndBlurOverTheSealedConnection() {
        val keys = ScreenKeys.fresh()
        val got = arrayOfNulls<String>(1); val ok = booleanArrayOf(false)
        val ss = server(keys, got, ok)
        val ev = Events()
        val conn = ScreenConnection(listOf("127.0.0.1"), ss.localPort, keys, Surface(android.graphics.SurfaceTexture(0)), ev)
        conn.start()
        assertTrue("focus arrived", ev.focus.await(5, TimeUnit.SECONDS))
        assertEquals(1, ev.focusType)
        conn.send(Up.Text("سلام"))
        assertTrue("blur arrived", ev.blur.await(5, TimeUnit.SECONDS))
        assertTrue(ok[0])
        assertEquals(Up.Text("سلام"), Up.parse(got[0]!!))
        assertTrue(ev.end.await(5, TimeUnit.SECONDS))
        conn.close()
    }

    @Test fun aWrongKeyGetsNothing() {
        val keys = ScreenKeys.fresh()
        val got = arrayOfNulls<String>(1); val ok = booleanArrayOf(true)
        val ss = server(keys, got, ok)
        val ev = Events()
        ScreenConnection(listOf("127.0.0.1"), ss.localPort, ScreenKeys.fresh(), Surface(android.graphics.SurfaceTexture(0)), ev).start()
        assertTrue(ev.end.await(5, TimeUnit.SECONDS))
        assertEquals("the server saw a bad proof", false, ok[0])
        assertEquals(1L, ev.focus.count)
    }

    @Test fun noAddressAnswersSaysUnreachable() {
        val ev = Events()
        val free = ServerSocket(0).use { it.localPort }
        ScreenConnection(listOf("127.0.0.1"), free, ScreenKeys.fresh(), Surface(android.graphics.SurfaceTexture(0)), ev).start()
        assertTrue(ev.end.await(20, TimeUnit.SECONDS))
        assertEquals(ScreenConnection.UNREACHABLE, ev.error)
    }
}
