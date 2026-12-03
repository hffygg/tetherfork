package app.tether.screen

import app.tether.core.screen.ScreenWire
import app.tether.ext.ScreenExtension
import app.tether.ext.phoneExtensions
import app.tether.screens.PhoneFixture
import app.tether.screens.ScreenRunner
import app.tether.screens.Screens
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import java.io.File

/** The remote screen on the Android phone (docs/REMOTE-SCREEN.md): off by default, and only an extension. */
@RunWith(ScreenRunner::class)
class ScreenSessionsTest {
    private val app get() = PhoneFixture.app

    @Before fun setUp() = Screens.fresh()

    @Test fun offUntilTheOwnerTurnsItOnAndThenRefusedNothingElse() {
        assertFalse("off by default", ScreenSessions.enabled(app))
        assertEquals(ScreenWire.Refused.OFF, ScreenSessions.start(app, 1080, 6_000_000).optString("err"))
        assertFalse("off: no addresses in the status", ScreenSessions.statusJson(app).has(ScreenWire.STATUS_ADDRS))
        app.prefs.edit().putBoolean(ScreenSessions.PREF_ON, true).apply()
        val st = ScreenSessions.statusJson(app)
        assertTrue(st.getBoolean(ScreenWire.STATUS_ON)); assertTrue(st.has(ScreenWire.STATUS_ADDRS))
    }

    @Test fun theMobileNetworkIsNeverOffered() {
        for (n in listOf("rmnet_data0", "ccmni1", "v4-rmnet_data0", "clat4", "dummy0", "p2p0")) assertFalse(n, ScreenSessions.usable(n))
        for (n in listOf("wlan0", "swlan0", "ap0", "tun0", "eth0", "bt-pan")) assertTrue(n, ScreenSessions.usable(n))
    }

    @Test fun itIsAnExtensionAndNothingInTheCoreChanged() {
        assertTrue("registered beside echo", phoneExtensions(app).any { it is ScreenExtension })
        val ext = ScreenExtension(app)
        assertEquals("x.tether.screen", ext.id)
        assertTrue("its types are its own", ext.types.all { it.startsWith(ScreenWire.EXTENSION) })
        // Hub reaches extensions only from the fallback of its switch (ExtensionHookTest): nothing screen-specific there.
        val hub = File("src/main/java/app/tether/link/Hub.kt").readText()
        assertFalse("Hub knows nothing of the remote screen", hub.contains("screen.Screen") || hub.contains("ScreenSessions"))
    }

    @Test fun dialBackOnlyToWellFormedAddressesOnOurNetwork() {
        val ours = listOf(ScreenSessions.Addr("192.168.43.1", 24))
        assertTrue(ScreenSessions.onOurNetwork("192.168.43.57", ours))
        assertFalse("not ourselves", ScreenSessions.onOurNetwork("192.168.43.1", ours))
        assertFalse("another network", ScreenSessions.onOurNetwork("10.0.0.5", ours))
        assertFalse("not an address", ScreenSessions.onOurNetwork("a.b.c.d", ours))
        val tok = "0123456789abcdef0123456789abcdef"
        fun body(port: Int, t: String) = org.json.JSONObject().put("back", org.json.JSONArray(listOf("192.168.43.57", "x"))).put("bport", port).put("btok", t)
        val b = ScreenSessions.Back.of(body(40000, tok))!!
        assertEquals(listOf("192.168.43.57"), b.addrs); assertEquals(40000, b.port)
        assertEquals(null, ScreenSessions.Back.of(body(80, tok)))
        assertEquals(null, ScreenSessions.Back.of(body(40000, "zz")))
        assertEquals(null, ScreenSessions.Back.of(org.json.JSONObject()))
    }
}
