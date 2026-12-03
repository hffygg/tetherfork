package app.tether.core.screen

import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.DataOutputStream

/** The remote screen's own connection: sealed frames, the key proof, commands, video units and coordinates. */
class ScreenWireTest {
    private val keys = ScreenKeys.fresh()

    private fun sealed(vararg frames: ByteArray): ByteArray {
        val bo = ByteArrayOutputStream()
        val out = DataOutputStream(bo)
        val w = GcmFrames(keys.key, keys.ivDown)
        frames.forEach { w.write(out, it) }
        return bo.toByteArray()
    }

    @Test fun framesOpenInOrder() {
        val inp = DataInputStream(ByteArrayInputStream(sealed("one".toByteArray(), ByteArray(0), "three".toByteArray())))
        val r = GcmFrames(keys.key, keys.ivDown)
        assertEquals("one", String(r.read(inp)))
        assertEquals(0, r.read(inp).size)
        assertEquals("three", String(r.read(inp)))
    }

    @Test fun aChangedFrameDoesNotOpen() {
        val b = sealed("touch".toByteArray())
        b[b.size - 3] = (b[b.size - 3].toInt() xor 1).toByte()
        try { GcmFrames(keys.key, keys.ivDown).read(DataInputStream(ByteArrayInputStream(b))); fail("opened") } catch (_: Exception) {}
    }

    @Test fun aReplayedOrSkippedFrameDoesNotOpen() {
        val two = sealed("a".toByteArray(), "b".toByteArray())
        val first = two.copyOf(4 + 17)
        // The first frame sent twice: the second copy is read with counter 1.
        val replay = DataInputStream(ByteArrayInputStream(first + first))
        val r = GcmFrames(keys.key, keys.ivDown)
        r.read(replay)
        try { r.read(replay); fail("replay opened") } catch (_: Exception) {}
        // The second frame alone (the first dropped): read with counter 0.
        try { GcmFrames(keys.key, keys.ivDown).read(DataInputStream(ByteArrayInputStream(two.copyOfRange(first.size, two.size)))); fail("skip opened") }
        catch (_: Exception) {}
    }

    @Test fun theOtherDirectionsFramesDoNotOpen() {
        try { GcmFrames(keys.key, keys.ivUp).read(DataInputStream(ByteArrayInputStream(sealed("x".toByteArray())))); fail("opened") }
        catch (_: Exception) {}
    }

    @Test fun theProofNeedsTheKeyAndTheChallenge() {
        val challenge = ScreenWire.random(ScreenAuth.CHALLENGE)
        val proof = ScreenAuth.proof(keys.key, challenge)
        assertTrue(ScreenAuth.check(keys.key, challenge, proof))
        assertFalse("another challenge", ScreenAuth.check(keys.key, ScreenWire.random(ScreenAuth.CHALLENGE), proof))
        assertFalse("another key", ScreenAuth.check(ScreenKeys.fresh().key, challenge, proof))
    }

    @Test fun commandsRoundTripAndBadOnesAreDropped() {
        val all = listOf(Up.Touch('d', 10, 20), Up.Touch('m', 11, 21), Up.Touch('u', 12, 22), Up.Key(4, false), Up.Key(26, true),
            Up.Text("سلام دوست من"), Up.Text("two\nlines"), Up.Text(" "), Up.Composing("سل"), Up.Composing(""), Up.FinishComposing,
            Up.Delete(1, 0), Up.Action, Up.Password("pass word"), Up.Password(" Ab1!"))
        for (u in all) assertEquals(u, Up.parse(u.encode()))
        for (bad in listOf("", "d 1", "d -1 2", "d a b", "k 0", "k 9999", "w", "t", "f x", "x 1", "x -1 0", "rm -rf /"))
            assertNull(bad, Up.parse(bad))
    }

    @Test fun videoSplitsAtStartCodes() {
        val units = ArrayList<ByteArray>()
        val s = NalSplitter { units += it }
        val stream = byteArrayOf(0, 0, 0, 1, 0x67, 1, 2) + byteArrayOf(0, 0, 1, 0x68, 3) + byteArrayOf(0, 0, 0, 1, 0x65, 0, 0, 9)
        // In odd pieces, as a pipe delivers them.
        s.feed(stream.copyOfRange(0, 5)); s.feed(stream.copyOfRange(5, 9)); s.feed(stream.copyOfRange(9, stream.size)); s.end()
        assertEquals(3, units.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x67, 1, 2), units[0])
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x68, 3), units[1])
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x65, 0, 0, 9), units[2])
        assertEquals(listOf(7, 8, 5), units.map(NalSplitter::type))
    }

    /** A picture goes out when the stream pauses after it, not only when the next one starts (a still screen). */
    @Test fun videoUnitGoesOutWhenTheStreamPauses() {
        val units = ArrayList<ByteArray>()
        val s = NalSplitter { units += it }
        s.feed(byteArrayOf(0, 0, 0, 1, 0x65, 7, 8, 0, 0))
        s.idle()
        assertEquals("out before the next unit", 1, units.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x65, 7, 8), units[0])
        // The zeros kept were the next start code's: that unit comes whole, and nothing empty in between.
        s.feed(byteArrayOf(0, 1, 0x41, 5)); s.idle()
        assertEquals(2, units.size)
        assertArrayEquals(byteArrayOf(0, 0, 0, 1, 0x41, 5), units[1])
        s.idle(); s.end()
        assertEquals(2, units.size)

        // Through pump: each piece the pipe gives, then a pause, is a unit at once.
        val got = ArrayList<ByteArray>()
        val pieces = ArrayDeque(listOf(byteArrayOf(0, 0, 0, 1, 0x67, 1), byteArrayOf(0, 0, 0, 1, 0x65, 2)))
        val pipe = object : java.io.InputStream() {
            override fun read() = throw UnsupportedOperationException()
            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (pieces.isEmpty()) { assertEquals("both out before the end", 2, got.size); return -1 }
                val p = pieces.removeFirst(); p.copyInto(b, off); return p.size
            }
            override fun available() = 0
        }
        NalSplitter { got += it }.pump(pipe, quietMs = 0)
        assertEquals(listOf(7, 5), got.map(NalSplitter::type))
    }

    @Test fun phaseTwoCommandsRoundTripAndBadOnesAreRefused() {
        for (u in listOf(Up.Dark(true), Up.Dark(false), Up.Quality(720, 2_000_000), Up.Pattern("14789")))
            assertEquals(u, Up.parse(u.encode()))
        assertEquals(Up.Ping, Up.parse(Up.Ping.encode()))
        assertNull(Up.parse("z 1"))
        assertNull(Up.parse("p 2"))
        assertNull("too wide", Up.parse("q 9999 2000000"))
        assertNull("too few dots", Up.parse("g 123"))
        assertNull("a dot twice", Up.parse("g 12321"))
        assertNull("no dot 0", Up.parse("g 01234"))
    }

    @Test fun theReceivedCountRoundTripsAndANegativeOneIsRefused() {
        assertEquals(Up.Got(1234), Up.parse(Up.Got(1234).encode()))
        assertNull(Up.parse("r -1"))
        assertNull(Up.parse("r x"))
    }

    @Test fun inFlightTellsHowLongTheOldestFrameNotYetReceivedHasBeenOnItsWay() {
        val f = InFlight(cap = 3)
        f.sent(100); f.sent(200); f.sent(300)
        assertEquals("a client that never reports: nothing known", 0, f.oldest(1_000))
        f.received(1)
        assertTrue(f.reported)
        assertEquals(2, f.waiting())
        assertEquals(800, f.oldest(1_000))
        f.received(3)
        assertEquals("all received", 0, f.oldest(1_000))
        f.sent(400); f.sent(500); f.sent(600); f.sent(700)
        assertEquals("at most cap kept", 3, f.waiting())
        f.received(6)
        assertEquals(300, f.oldest(1_000))
        f.received(99)
        assertEquals(0, f.waiting())
    }

    @Test fun touchesCarryTheFingersTimingAndOldOnesStillParse() {
        assertEquals(Up.Touch('m', 10, 20, 135), Up.parse(Up.Touch('m', 10, 20, 135).encode()))
        assertEquals(Up.Touch('d', 10, 20), Up.parse("d 10 20"))
        assertEquals(-1L, (Up.parse("u 1 2") as Up.Touch).t)
        assertNull(Up.parse("m 1 2 -5"))
    }

    /** A finger that slides off the picture stays on its edge, so the gesture can end; a down there is still nothing. */
    @Test fun aGestureLeavingThePictureIsClampedToItsEdge() {
        assertNull(ScreenGeometry.toPhone(270f, 10f, 540, 1300, 1080, 2340))
        assertEquals(540 to 0, ScreenGeometry.toPhone(270f, 10f, 540, 1300, 1080, 2340, clamp = true))
        assertEquals(1079 to 2339, ScreenGeometry.toPhone(600f, 1299f, 540, 1300, 1080, 2340, clamp = true))
    }

    @Test fun patternPathGoesThroughEachDotCentre() {
        // A 300×300 grid at (100, 1000): dot centres 50, 150, 250 px into it.
        val path = ScreenGeometry.patternPath("1235", 100, 1000, 400, 1300, steps = 2)
        assertEquals(150 to 1050, path.first())
        assertEquals(250 to 1150, path.last())
        assertTrue((350 to 1050) in path)
        assertEquals("start, a midpoint per line, each dot", 4 + 3, path.size)
    }

    @Test fun videoSizeAndTouchMapping() {
        assertEquals(1072 to 2320, ScreenGeometry.video(1080, 2340, 1080))
        assertEquals(720 to 1552, ScreenGeometry.video(1080, 2340, 720))
        // A 1080×2340 phone shown in a 540×1300 view: scale 0.5, 65 px bands above and below.
        assertEquals(540 to 1170, ScreenGeometry.toPhone(270f, 650f, 540, 1300, 1080, 2340))
        assertEquals(0 to 0, ScreenGeometry.toPhone(0f, 65f, 540, 1300, 1080, 2340))
        assertNull("in the band", ScreenGeometry.toPhone(270f, 10f, 540, 1300, 1080, 2340))
        assertNull(ScreenGeometry.toPhone(1f, 1f, 0, 0, 1080, 2340))
    }

    @Test fun sizeFrame() {
        val f = Down.size(1080, 2340, 720, 1552)
        assertEquals(Down.SIZE, f[0])
        assertArrayEquals(intArrayOf(1080, 2340, 720, 1552), Down.readSize(f))
    }

    @Test fun keysAndHex() {
        assertArrayEquals(keys.key, ScreenWire.unhex(ScreenWire.hex(keys.key)))
        assertFalse(keys.ivDown.contentEquals(keys.ivUp))
        try { ScreenWire.unhex("zz"); fail() } catch (_: IllegalArgumentException) {}
    }
}
