package app.tether.helper

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** The helper starts the screen server only with arguments of the server's own shape. */
class ScreenLaunchTest {
    private val good = listOf("41234", "ab".repeat(32), "cd".repeat(12), "ef".repeat(12), "1080", "6000000", "52345",
        "0f".repeat(16), "app.tether/app.tether.screen.RemoteKeyboard", "null")

    @Test fun theServersArgumentsPass() = assertTrue(ScreenLaunch.valid(good))

    @Test fun anythingElseIsRefused() {
        assertFalse("too few", ScreenLaunch.valid(good.dropLast(1)))
        assertFalse("too many", ScreenLaunch.valid(good + "x"))
        assertFalse("shell", ScreenLaunch.valid(good.toMutableList().apply { this[9] = "a;rm -rf /" }))
        assertFalse("not a number", ScreenLaunch.valid(good.toMutableList().apply { this[0] = "-1" }))
        assertFalse("not hex", ScreenLaunch.valid(good.toMutableList().apply { this[1] = "zz".repeat(32) }))
        assertFalse("option", ScreenLaunch.valid(good.toMutableList().apply { this[8] = "--x" }))
    }
}
