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
}
