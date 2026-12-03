package app.tether.client.screens

import app.tether.client.screen.PinStore
import app.tether.client.screens.ClientFixture.app
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/**
 * The remembered unlock secret (docs/REMOTE-SCREEN.md): without this phone's Keystore (here, on the JVM) nothing is
 * stored, never the secret in the clear; the pattern flag and Forget work on their own.
 */
@RunWith(ScreenRunner::class)
class PinStoreTest {
    @Before fun setUp() { Screens.fresh() }

    @Test fun withoutTheKeystoreNothingIsKept() {
        val p = PinStore(app)
        assertFalse(p.has)
        assertFalse("saving fails rather than storing it in the clear", p.save("1234"))
        assertFalse(p.has)
        assertNull(p.load())
    }

    @Test fun thePatternFlagIsForgottenWithTheSecret() {
        val p = PinStore(app)
        p.isPattern = true
        assertTrue(PinStore(app).isPattern)
        p.forget()
        assertFalse(PinStore(app).isPattern)
        assertNull(p.load())
    }
}
