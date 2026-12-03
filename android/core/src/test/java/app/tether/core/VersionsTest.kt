package app.tether.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

/** The version rules (docs/RELEASING.md, "Going back to an earlier version"). */
class VersionsTest {
    @Test fun orderIsTheOldVersionCodeRule() {
        assertEquals(1_020_999L, Versions.order("1.2.9"))
        assertEquals(1_021_099L, Versions.order("1.2.10"))
        assertEquals(1_030_002L, Versions.order("1.3.0-rc.2"))
        assertEquals(1_050_199L, Versions.order("v1.5.1"))
        assertNull(Versions.order("nightly"))
    }

    @Test fun everyReleaseFromOnePointFiveHasOnePointFivesCode() {
        assertEquals(1_040_399L, Versions.code("1.4.3"))
        assertEquals(1_050_002L, Versions.code("1.5.0-rc.2"))
        for (v in listOf("1.5.0", "1.5.1", "1.6.0-rc.1", "1.10.4", "2.0.0")) assertEquals(v, Versions.PINNED_CODE, Versions.code(v))
    }

    @Test fun newerByName() {
        assertTrue(Versions.newer("1.5.1", "1.5.0"))
        assertTrue(Versions.newer("1.5.10", "1.5.9"))
        assertTrue(Versions.newer("1.5.1", "1.5.1-rc.3"))
        assertTrue(Versions.newer("1.5.1", null))
        assertTrue(Versions.newer("1.5.1", "a local build"))
        assertFalse(Versions.newer("1.5.0", "1.5.1"))
        assertFalse(Versions.newer("1.5.1", "1.5.1"))
        assertFalse(Versions.newer("nightly", "1.0.0"))
    }
}
