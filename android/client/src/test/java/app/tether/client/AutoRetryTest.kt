package app.tether.client

import app.tether.client.screen.AutoRetry
import app.tether.client.screen.ScreenConnection
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The remote screen's reconnect-by-itself rule, and the decoder figures it writes to the journal. */
class AutoRetryTest {
    @Test fun threeTriesAMinuteThenTheProblemShows() {
        val r = AutoRetry()
        assertTrue(r.take(0)); assertTrue(r.take(10_000)); assertTrue(r.take(20_000))
        assertFalse(r.take(30_000))
        // A minute after the first try, one more is allowed again.
        assertTrue(r.take(60_001))
        assertFalse(r.take(60_002))
    }

    @Test fun aQuietMinuteStartsAfresh() {
        val r = AutoRetry(max = 2, windowMs = 1000)
        assertTrue(r.take(0)); assertTrue(r.take(1)); assertFalse(r.take(2))
        assertTrue(r.take(5000)); assertTrue(r.take(5001)); assertFalse(r.take(5002))
    }

    @Test fun decoderFiguresReadAsALine() {
        val s = ScreenConnection.Stats().apply { inp = 120; out = 118; maxBehind = 4; waitNs = 35_000_000; dropped = 1; skipped = 3 }
        assertEquals("decoder: 120 units in, 118 pictures out, at most 4 behind, waited 35 ms for its input, 1 dropped, 3 stale pictures not shown", s.toString())
    }
}
