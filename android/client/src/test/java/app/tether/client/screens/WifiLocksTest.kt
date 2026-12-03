package app.tether.client.screens

import app.tether.client.screen.WifiLocks
import app.tether.client.screens.ClientFixture.app
import org.junit.Assert.assertEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** Both Wi-Fi locks are taken while the remote screen is shown and let go after (docs/REMOTE-SCREEN.md). */
@RunWith(ScreenRunner::class)
class WifiLocksTest {
    @Before fun setUp() { Screens.fresh() }

    @Test fun takesLowLatencyAndHighPerformanceThenLetsGo() {
        val w = WifiLocks(app)
        assertEquals(2, w.count)
        assertEquals(0, w.held)
        w.acquire(); w.acquire()
        assertEquals("not reference-counted: taking twice still holds each once", 2, w.held)
        w.release()
        assertEquals(0, w.held)
    }
}
