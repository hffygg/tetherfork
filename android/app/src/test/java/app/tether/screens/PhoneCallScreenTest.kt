package app.tether.screens

import android.app.Notification
import android.app.NotificationManager
import android.telecom.Call
import android.telecom.CallAudioState
import app.tether.R
import app.tether.TetherApp
import app.tether.link.Hub
import app.tether.screens.PhoneFixture.ADA
import app.tether.screens.PhoneFixture.BOB
import app.tether.screens.PhoneFixture.app
import app.tether.screens.PhoneFixture.call
import app.tether.screens.PhoneFixture.telecomAsked
import app.tether.screens.Screens.has
import app.tether.screens.Screens.tap
import app.tether.screens.Screens.texts
import app.tether.telecom.CallRegistry
import app.tether.telecom.TetherInCallService
import app.tether.ui.CallActivity
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf

/**
 * The Android phone's own call screen and call notification, with Telecom calls in every state: which call it shows
 * (ringing before active before held, never an ended one), what a local call and a bridged call offer, and that the
 * taps reach Telecom.
 */
@RunWith(ScreenRunner::class)
class PhoneCallScreenTest {
    private fun s(id: Int, vararg args: Any) = app.getString(id, *args)

    @Before fun setUp() {
        Screens.fresh()
        PhoneFixture.inCallService()
    }

    @After fun tearDown() = PhoneFixture.endAll()

    private fun open() = PhoneFixture.open(CallActivity::class.java).get()

    private fun notification(): Notification? =
        shadowOf(app.getSystemService(NotificationManager::class.java)).getNotification(TetherInCallService.NOTIF_CALL)

    @Test fun aRingingCallOffersDeclineAndAnswerAndTheTapsReachTelecom() {
        call(ADA, Call.STATE_RINGING, name = "Ada Test")
        val a = open()
        assertTrue(texts(a).toString(), has(a, "Ada Test") && has(a, s(R.string.call_incoming)))
        assertFalse("no mute while ringing", has(a, s(R.string.call_mute)))
        tap(a, s(R.string.answer))
        assertTrue("$telecomAsked", telecomAsked.any { it.startsWith("answerCall") })
        tap(a, s(R.string.decline))
        assertTrue("$telecomAsked", telecomAsked.any { it.startsWith("rejectCall") })
    }

    @Test fun aLocalCallHasMuteKeypadSpeakerHoldAndEnd() {
        call(BOB, Call.STATE_ACTIVE, out = true, name = "Bob Test", since = System.currentTimeMillis() - 5_000)
        val a = open()
        for (t in listOf(R.string.call_mute, R.string.call_keypad, R.string.speaker, R.string.call_hold, R.string.end_call))
            assertTrue("${s(t)}: ${texts(a)}", has(a, s(t)))
        tap(a, s(R.string.call_mute))
        assertTrue("muted through the in-call service", PhoneFixture.service.callAudioState.isMuted)
        tap(a, s(R.string.speaker))
        assertEquals(CallAudioState.ROUTE_SPEAKER, PhoneFixture.service.callAudioState.route)
        tap(a, s(R.string.call_hold))
        assertTrue("$telecomAsked", telecomAsked.any { it.startsWith("holdCall") })
        tap(a, s(R.string.end_call))
        assertTrue("$telecomAsked", telecomAsked.any { it.startsWith("disconnectCall") })
    }

    @Test fun theKeypadSendsTones() {
        call(BOB, Call.STATE_ACTIVE, out = true, since = System.currentTimeMillis())
        val a = open()
        tap(a, s(R.string.call_keypad))
        tap(a, "5")
        assertTrue("$telecomAsked", telecomAsked.any { it.startsWith("playDtmfTone") && it.contains("5") })
        assertTrue("the digits typed show: ${texts(a)}", has(a, "5"))
        tap(a, s(R.string.call_keypad_hide))
        assertTrue(texts(a).toString(), has(a, s(R.string.call_mute)))
    }

    @Test fun aBridgedCallKeepsOnlySpeakerTakeHereAndEnd() {
        PhoneFixture.bridged(true)
        try {
            call(BOB, Call.STATE_ACTIVE, out = true, since = System.currentTimeMillis())
            val a = open()
            assertTrue(texts(a).toString(), has(a, s(R.string.speaker)) && has(a, s(R.string.take_here)) && has(a, s(R.string.end_call)))
            for (t in listOf(R.string.call_mute, R.string.call_keypad, R.string.call_hold)) assertFalse(s(t), has(a, s(t)))
            // Taking the call here leaves no client owning its audio (the screen then gets its full controls back,
            // redrawn in the background, so they are checked before this tap, not after it).
            tap(a, s(R.string.take_here))
            assertTrue(PhoneFixture.app.hub.audio.owner == null)
        } finally { PhoneFixture.bridged(false) }
    }

    @Test fun callWaitingShowsTheRingingCallWithHoldAndAnswer() {
        call(BOB, Call.STATE_ACTIVE, out = true, name = "Bob Test", since = System.currentTimeMillis())
        call(ADA, Call.STATE_RINGING, name = "Ada Test")
        val a = open()
        assertEquals("the ringing call is the one shown", "Ada Test", texts(a).first())
        assertTrue(texts(a).toString(), has(a, s(R.string.call_second, "Bob Test", s(R.string.call_active))))
        assertTrue(texts(a).toString(), has(a, s(R.string.call_hold_answer)) && has(a, s(R.string.call_end_answer)) && has(a, s(R.string.decline)))
        tap(a, s(R.string.call_hold_answer))
        assertTrue("$telecomAsked", telecomAsked.any { it.startsWith("answerCall") })
    }

    @Test fun anActiveAndAHeldCallOfferSwap() {
        call(ADA, Call.STATE_HOLDING, name = "Ada Test")
        call(BOB, Call.STATE_ACTIVE, out = true, name = "Bob Test", since = System.currentTimeMillis())
        val a = open()
        assertEquals("the active call is shown, not the held one", "Bob Test", texts(a).first())
        assertTrue(texts(a).toString(), has(a, s(R.string.call_swap)))
        tap(a, s(R.string.call_swap))
        assertTrue("$telecomAsked", telecomAsked.any { it.startsWith("unholdCall") })
    }

    @Test fun anEndedCallIsNeverTheOneShown() {
        call(ADA, Call.STATE_DISCONNECTED, name = "Ada Test")
        call(BOB, Call.STATE_ACTIVE, out = true, name = "Bob Test", since = System.currentTimeMillis())
        val a = open()
        assertEquals("Bob Test", texts(a).first())
    }

    @Test fun theScreenClosesWithoutCallsAndWhenTheLastOneEnds() {
        assertTrue("nothing to show", open().isFinishing)
        val c = call(BOB, Call.STATE_ACTIVE, out = true, since = System.currentTimeMillis())
        val a = open()
        assertFalse(a.isFinishing)
        PhoneFixture.remove(c)
        Screens.later(600)
        assertTrue(a.isFinishing)
    }

    @Test fun aDualSimPhoneAsksForTheSimWhenTelecomDoes() {
        PhoneFixture.twoSims()
        call(BOB, Call.STATE_SELECT_PHONE_ACCOUNT, out = true)
        val a = open()
        assertTrue(texts(a).toString(), has(a, s(R.string.call_choose_sim)) && has(a, "Line A") && has(a, "Line B"))
        tap(a, "Line B")
        assertTrue("$telecomAsked", PhoneFixture.telecomArgs.any { (m, a) -> m == "phoneAccountSelected" && PhoneFixture.handle(3) in a })
    }

    // ------------------------------------------------------------------ the call notification

    @Test fun theCallNotificationFollowsTheCallShown() {
        call(ADA, Call.STATE_RINGING, name = "Ada Test")
        val n = notification()
        assertNotNull(n)
        assertEquals(Notification.CATEGORY_CALL, n!!.category)
        assertNotNull("rings over the lock screen", n.fullScreenIntent)
        assertEquals("a ringing call pops up", TetherApp.CH_CALLS, n.channelId)
        val c = CallRegistry.list().single()
        PhoneFixture.remove(PhoneFixture.service.calls.single())
        assertNull("no call: no notification", notification())
        assertTrue(CallRegistry.list().isEmpty())
        assertEquals("ringing", c.state)
    }

    @Test fun aCallPlacedFromAClientNeverPopsUpOrWakesThisPhone() {
        PhoneFixture.bridged(true)
        try {
            call(BOB, Call.STATE_DIALING, out = true)
            // On the quiet channel, where Android never launches its full-screen intent (kept: Android 12+ shows a call
            // notification, and Samsung its green call chip, only with one).
            assertEquals("quiet: never pops up", TetherApp.CH_CALLS_QUIET, notification()?.channelId)
            assertNotNull("call style kept", notification()?.fullScreenIntent)
            call(BOB, Call.STATE_ACTIVE, out = true, since = System.currentTimeMillis())
            assertEquals(TetherApp.CH_CALLS_QUIET, notification()?.channelId)
            // Opened by a tap: it neither turns the screen on nor stays over the lock screen while the client has the call.
            val a = open()
            assertFalse("turns the screen on", shadowOf(a).turnScreenOn)
            assertFalse("over the lock screen", shadowOf(a).showWhenLocked)
        } finally { PhoneFixture.bridged(false) }
    }

    @Test fun aRingingPopUpWakesTheScreenOnceOnly() {
        call(ADA, Call.STATE_RINGING, name = "Ada Test")
        val c = PhoneFixture.open(CallActivity::class.java) { putExtra("auto", true) }
        val a = c.get()
        assertTrue("over the lock screen while ringing", shadowOf(a).showWhenLocked)
        // Shown: the power button can turn the screen off again.
        assertFalse(shadowOf(a).turnScreenOn)
    }

    /** Issue #43: Android refused the call notification with an exception, which ended the app and its link. */
    @Test @org.robolectric.annotation.Config(shadows = [RefusingCallStyle::class])
    fun aRefusedCallNotificationNeverEndsTheApp() {
        call(ADA, Call.STATE_RINGING, name = "Ada Test")
        val n = notification()
        assertNotNull("the plain notification instead", n)
        assertEquals(listOf(s(R.string.call_decline), s(R.string.call_answer)), n!!.actions.map { it.title.toString() })
        assertEquals(1, CallRegistry.list().size)
    }

    /**
     * A state callback Android delivers after the call was removed must not bring the call back (1.3.0: a call "still
     * going" hours later and its notification re-posted).
     */
    @Test fun aLateCallbackAfterTheEndBringsNothingBack() {
        val c = call(BOB, Call.STATE_ACTIVE, out = true, since = System.currentTimeMillis())
        val events = ArrayList<String>()
        val on = booleanArrayOf(true)
        CallRegistry.addListener { if (on[0]) events += it.state }
        try {
            val posted = PhoneFixture.callbacks(c)
            assertTrue("the app watches the call", posted.isNotEmpty())
            PhoneFixture.setState(c, Call.STATE_DISCONNECTED)
            PhoneFixture.remove(c)
            assertEquals("the end reaches the clients", "ended", events.last())
            assertNull(notification())
            events.clear()
            // Late: what Android had posted to the call's callbacks before the removal arrives now.
            PhoneFixture.setState(c, Call.STATE_ACTIVE)
            for (cb in posted) { cb.onStateChanged(c, Call.STATE_ACTIVE); cb.onDetailsChanged(c, c.details) }
            Screens.idle()
            assertEquals("clients hear nothing more about it", emptyList<String>(), events)
            assertTrue("no call came back: ${CallRegistry.list()}", CallRegistry.list().isEmpty())
            assertNull("no notification came back", notification())
            assertTrue("no call screen for it", PhoneFixture.open(CallActivity::class.java).get().isFinishing)
        } finally { on[0] = false }
    }
}
