package app.tether.client

import app.tether.client.screen.DialBack
import app.tether.core.screen.ScreenWire
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Test
import java.net.Socket
import java.util.concurrent.Executors
import java.util.concurrent.TimeUnit

/**
 * Dial-back (docs/REMOTE-SCREEN.md): the phone's server connecting out to the client counts only once it has sent the
 * one-time token from the request; anything else that connects is dropped, and closing ends the wait.
 */
class DialBackTest {
    @Test fun onlyAConnectionWithTheTokenCounts() {
        val b = assertNotNullOf(DialBack.open())
        try {
            val f = b.fields(listOf("192.168.43.2"))
            assertEquals("192.168.43.2", f.getJSONArray("back").getString(0))
            assertEquals(b.port, f.getInt("bport"))
            val token = ScreenWire.unhex(f.getString("btok"))
            val waiting = Executors.newSingleThreadExecutor().submit<Socket?> { b.next() }
            // A stranger with the wrong token, then the phone with the right one.
            Socket("127.0.0.1", b.port).use { it.getOutputStream().write(ByteArray(token.size)); it.getOutputStream().flush()
                val phone = Socket("127.0.0.1", b.port)
                phone.getOutputStream().write(token); phone.getOutputStream().flush()
                val got = waiting.get(10, TimeUnit.SECONDS)
                assertNotNull(got)
                assertEquals(phone.localPort, got!!.port)
                got.close(); phone.close()
            }
        } finally { b.close() }
    }

    @Test fun closingEndsTheWait() {
        val b = assertNotNullOf(DialBack.open())
        val waiting = Executors.newSingleThreadExecutor().submit<Socket?> { b.next() }
        Thread.sleep(100)
        b.close()
        assertNull(waiting.get(10, TimeUnit.SECONDS))
    }

    private fun <T> assertNotNullOf(v: T?): T { assertNotNull(v); return v!! }
}
