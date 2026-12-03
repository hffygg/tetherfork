package app.tether.client

import app.tether.client.screen.NewestPicture
import org.junit.Assert.assertEquals
import org.junit.Test

/** The remote screen shows the newest decoded picture: a burst of them is not played out one by one. */
class NewestPictureTest {
    @Test fun oneAtATimeEachIsShown() {
        val n = NewestPicture()
        assertEquals(-1, n.ready(3)); assertEquals(3, n.show())
        assertEquals(-1, n.ready(4)); assertEquals(4, n.show())
        assertEquals("nothing held", -1, n.show())
    }

    @Test fun aBurstShowsOnlyTheNewest() {
        val n = NewestPicture()
        assertEquals(-1, n.ready(1))
        assertEquals("the older one is released unshown", 1, n.ready(2))
        assertEquals(2, n.ready(5))
        assertEquals(5, n.held)
        assertEquals(5, n.show())
        assertEquals(-1, n.held)
    }
}
