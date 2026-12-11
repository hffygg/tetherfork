package app.tether.helper

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SystemLinkTest {
    @Test fun `nothing is not a dead system`() {
        assertFalse(SystemLink.isDeadSystem(null))
    }

    @Test fun `ordinary errors are not a dead system`() {
        assertFalse(SystemLink.isDeadSystem(IllegalStateException("not available in mode 0")))
        assertFalse(SystemLink.isDeadSystem(java.io.IOException("Broken pipe")))
        // Any app's binder can die: only the system's dying makes the helper's context useless.
        assertFalse(SystemLink.isDeadSystem(RuntimeException("android.os.DeadObjectException")))
    }

    @Test fun `a message naming DeadSystemException is a dead system`() {
        // As the S23 FE's session ended: "android.os.DeadSystemRuntimeException: android.os.DeadSystemException".
        assertTrue(SystemLink.isDeadSystem(RuntimeException("android.os.DeadSystemException")))
    }

    @Test fun `a dead system deep in the cause chain is found`() {
        val inner = RuntimeException("android.os.DeadSystemException")
        val wrapped = IllegalStateException("capture failed", RuntimeException("binder call", inner))
        assertTrue(SystemLink.isDeadSystem(wrapped))
    }

    @Test fun `a cause chain that points at itself ends`() {
        val loop = object : RuntimeException("loop") { override val cause: Throwable get() = this }
        assertFalse(SystemLink.isDeadSystem(loop))
    }

    @Test fun `verdict is null while the link is fine`() {
        assertNull(SystemLink.verdict(null, 1234, 1234))
        // /proc not visible to the shell: no pid comparison, no false alarm.
        assertNull(SystemLink.verdict(null, null, null))
        assertNull(SystemLink.verdict(null, 1234, null))
    }

    @Test fun `verdict names a dead system answer`() {
        val why = SystemLink.verdict(RuntimeException("android.os.DeadSystemException"), 1234, 1234)
        assertNotNull(why)
        assertTrue(why!!.contains("DeadSystemException"))
    }

    @Test fun `verdict names a restarted system_server`() {
        val why = SystemLink.verdict(null, 1234, 5678)
        assertEquals("Android's system restarted (system_server pid 1234, now 5678)", why)
    }

    @Test fun `cmdline reads the first argument`() {
        assertEquals("system_server", SystemLink.cmdline("system_server\u0000".toByteArray()))
        assertEquals("app_process", SystemLink.cmdline("app_process\u0000/system/bin\u0000--nice-name\u0000".toByteArray()))
        assertEquals("system_server", SystemLink.cmdline("system_server".toByteArray()))
        assertEquals("", SystemLink.cmdline(ByteArray(0)))
    }
}
