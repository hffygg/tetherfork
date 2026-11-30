package app.tether.client

import android.view.KeyEvent
import app.tether.client.ext.ScreenClientExtension
import app.tether.client.screen.ScreenModel
import app.tether.client.screen.ScreenModel.Card
import app.tether.client.screen.ScreenModel.Net
import app.tether.core.Message
import app.tether.core.ext.EchoExtension
import app.tether.core.ext.ExtensionRegistry
import app.tether.core.ext.ExtensionSession
import app.tether.core.ext.TetherExtension
import app.tether.core.screen.ScreenWire
import app.tether.core.screen.Up
import org.json.JSONArray
import org.json.JSONObject
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The remote screen on the Android client (docs/REMOTE-SCREEN.md): asked for over a real session as an extension
 * (only between two sides that have it; the link's core traffic is untouched), and the rules the Link card and the
 * viewer follow.
 */
class RemoteScreenTest {
    /** The Android phone's side, as ScreenExtension answers: an offer, or `{err}` when switched off. */
    class FakePhoneScreen(var on: Boolean = true) : TetherExtension {
        override val id = ScreenWire.EXTENSION
        override val types = setOf(ScreenWire.START, ScreenWire.OFFER, ScreenWire.STOP)
        val stops = ArrayList<Message>()
        override fun onMessage(session: ExtensionSession, message: Message) {
            when (message.t) {
                ScreenWire.START -> session.reply(message, if (!on) JSONObject().put("err", ScreenWire.Refused.OFF)
                    else JSONObject().put("addrs", JSONArray().put("192.168.43.1")).put("port", 40404).put("key", "00".repeat(16))
                        .put("ivd", "01020304").put("ivu", "05060708"), ScreenWire.OFFER)
                ScreenWire.STOP -> stops += message
            }
        }
    }

    private fun linked(phoneScreen: TetherExtension?, client: ScreenClientExtension): TestClient {
        val phone = FakePhone().apply {
            extensions = ExtensionRegistry().apply { register(EchoExtension()); phoneScreen?.let(::register); start() }
        }
        val reg = ExtensionRegistry().apply { register(EchoExtension()); register(client); start() }
        val c = TestClient(phone, extensions = reg)
        phone.paired += app.tether.core.P256.encode(c.key.public)
        c.connect()
        return c
    }

    @Test fun aStartIsAnsweredWithTheOfferAndStopReachesThePhone() {
        val screen = FakePhoneScreen()
        val ext = ScreenClientExtension()
        val c = linked(screen, ext)
        val s = ext.session(c.extensions!!.sessions(ext))
        assertNotNull("both sides have the remote screen", s)
        var offer: JSONObject? = null
        ext.onOffer = { offer = it }
        assertTrue(ext.start(s!!, 1080, 6_000_000))
        c.pump()
        assertEquals(40404, offer?.optInt("port"))
        assertNotNull("its keys read", app.tether.client.screen.ScreenConnection.keysOf(offer!!))
        ext.stop(s); c.pump()
        assertEquals(1, screen.stops.size)
        assertNull("nothing for the user to see", c.state.problem)
    }

    @Test fun aPhoneThatHasItOffSaysSo() {
        val ext = ScreenClientExtension()
        val c = linked(FakePhoneScreen(on = false), ext)
        var offer: JSONObject? = null
        ext.onOffer = { offer = it }
        ext.start(ext.session(c.extensions!!.sessions(ext))!!, 1080, 6_000_000)
        c.pump()
        assertEquals(ScreenWire.Refused.OFF, offer?.optString("err"))
    }

    @Test fun aPhoneWithoutItIsNeverAsked() {
        val ext = ScreenClientExtension()
        val c = linked(null, ext)
        assertNull("an older Android phone: no session, nothing sent", ext.session(c.extensions!!.sessions(ext)))
        assertFalse(c.phone.got.any { it.t.startsWith(ScreenWire.EXTENSION) })
    }

    // ------------------------------------------------------------------ rules

    @Test fun sameNetworkAndOrder() {
        assertTrue(ScreenModel.sameNetwork(Net("192.168.43.1", 24), Net("192.168.43.77", 24)))
        assertFalse(ScreenModel.sameNetwork(Net("192.168.43.1", 24), Net("192.168.1.7", 24)))
        assertTrue("the shorter prefix counts", ScreenModel.sameNetwork(Net("10.0.0.1", 8), Net("10.20.30.40", 24)))
        assertFalse(ScreenModel.sameNetwork(Net("nonsense", 24), Net("10.0.0.1", 24)))
        assertEquals(listOf("192.168.1.20", "100.64.0.9"),
            ScreenModel.order(listOf(Net("100.64.0.9", 32), Net("192.168.1.20", 24)), listOf(Net("192.168.1.33", 24))))
    }

    @Test fun theCardSaysWhetherItCanOpen() {
        fun st(on: Boolean, vararg ip: Pair<String, Int>) = JSONObject().put("on", on)
            .put("addrs", JSONArray().apply { ip.forEach { (a, p) -> put(JSONObject().put("ip", a).put("prefix", p)) } })
        val mine = listOf(Net("192.168.43.77", 24))
        assertEquals(Card.NOT_CONNECTED, ScreenModel.card(false, true, st(true), mine))
        assertEquals(Card.NEEDS_UPDATE, ScreenModel.card(true, false, null, mine))
        assertEquals(Card.OFF, ScreenModel.card(true, true, st(false), mine))
        assertEquals(Card.OFF, ScreenModel.card(true, true, null, mine))
        assertEquals(Card.NO_NETWORK, ScreenModel.card(true, true, st(true), mine))
        assertEquals(Card.READY, ScreenModel.card(true, true, st(true, "192.168.43.1" to 24), mine))
        assertEquals(Card.MAYBE, ScreenModel.card(true, true, st(true, "10.1.1.1" to 24), mine))
    }

    @Test fun unlockWakesSwipesAndTypesThePin() {
        val steps = ScreenModel.unlock("1234", 1000, 2000).map { it.first }
        assertEquals(Up.Key(KeyEvent.KEYCODE_WAKEUP, false), steps.first())
        assertEquals(Up.Touch('d', 500, 1700), steps[1])
        assertEquals(Up.Touch('u', 500, 740), steps[10])
        assertEquals(listOf(KeyEvent.KEYCODE_1, KeyEvent.KEYCODE_2, KeyEvent.KEYCODE_3, KeyEvent.KEYCODE_4, KeyEvent.KEYCODE_ENTER),
            steps.drop(11).map { (it as Up.Key).code })
        val pw = ScreenModel.unlock("pass word", 1000, 2000).map { it.first }
        assertEquals(listOf(Up.Text("pass word"), Up.Action), pw.drop(11))
        assertEquals("no secret: only wake and swipe", 11, ScreenModel.unlock("", 1000, 2000).size)
    }

    /** As the phone counts a pattern: a line over a dot not yet in takes it in; one already in is crossed. */
    @Test fun aPatternCountsTheDotsItsLinesPassOver() {
        assertEquals("123", ScreenModel.patternDots(listOf(1, 3)))
        assertEquals("15963", ScreenModel.patternDots(listOf(1, 9, 3)))
        assertEquals("51237", ScreenModel.patternDots(listOf(5, 1, 3, 7)))
        assertEquals("215963", ScreenModel.patternDots(listOf(2, 1, 9, 3)))
        assertEquals("not opposite through a centre", "1678", ScreenModel.patternDots(listOf(1, 6, 7, 8)))
        assertEquals("a dot twice counts once", "1478", ScreenModel.patternDots(listOf(1, 4, 1, 7, 8)))
    }

    @Test fun qualityPresetsFallBackToBalanced() {
        assertEquals(ScreenModel.Quality.BALANCED, ScreenModel.Quality.of(null))
        assertEquals(ScreenModel.Quality.BALANCED, ScreenModel.Quality.of("nonsense"))
        assertEquals(ScreenModel.Quality.FAST, ScreenModel.Quality.of("FAST"))
        // Each one is a quality the phone accepts.
        for (q in ScreenModel.Quality.entries) assertEquals(Up.Quality(q.maxW, q.bitRate), Up.parse(Up.Quality(q.maxW, q.bitRate).encode()))
    }
}
