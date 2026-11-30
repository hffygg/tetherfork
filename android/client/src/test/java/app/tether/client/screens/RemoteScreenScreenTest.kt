package app.tether.client.screens

import app.tether.client.R
import app.tether.client.screens.ClientFixture.app
import app.tether.client.screens.Screens.byDesc
import app.tether.client.screens.Screens.has
import app.tether.client.screens.Screens.started
import app.tether.client.screens.Screens.tap
import app.tether.client.screens.Screens.texts
import app.tether.client.ui.MainActivity
import app.tether.client.ui.RemoteScreenActivity
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith

/** The remote screen's card in the Link tab and its viewer, without a phone to show (docs/REMOTE-SCREEN.md). */
@RunWith(ScreenRunner::class)
class RemoteScreenScreenTest {
    private fun s(id: Int, vararg args: Any) = app.getString(id, *args)

    @Before fun setUp() {
        Screens.fresh()
        ClientFixture.paired()
    }

    @Test fun theLinkTabHasTheCardAndItWaitsForTheLink() {
        val a = ClientFixture.open(MainActivity::class.java).get()
        tap(byDesc(a, s(R.string.tab_link)))
        assertTrue(texts(a).toString(), has(a, s(R.string.screen_title)) && has(a, s(R.string.screen_card_sub)))
        assertTrue("not linked: it says so", has(a, s(R.string.screen_card_offline)))
        val open = Screens.find(a, s(R.string.screen_open))!!
        assertFalse("Open waits for the link", open.isEnabled)
    }

    @Test fun theViewerSaysWhyItShowsNothingAndOffersFullScreen() {
        val a = ClientFixture.open(RemoteScreenActivity::class.java).get()
        Screens.idle()
        assertTrue(texts(a).toString(), has(a, s(R.string.screen_try_again)))
        // The bars of layout C, and the switch to full screen (D).
        for (k in listOf(R.string.screen_key_back, R.string.screen_key_home, R.string.screen_key_recents, R.string.screen_key_power))
            assertTrue(s(k), has(a, s(k)))
        tap(byDesc(a, s(R.string.screen_full)))
        assertFalse("the bottom bar gives way to the floating one", has(a, s(R.string.screen_key_home)))
        assertTrue(byDesc(a, s(R.string.screen_full_exit)) != null)
        tap(byDesc(a, s(R.string.screen_full_exit)))
        assertTrue(has(a, s(R.string.screen_key_home)))
        tap(byDesc(a, s(R.string.back)))
        assertEquals(true, a.isFinishing)
        assertEquals(null, started())
    }
}
