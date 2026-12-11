package app.tether.helper

import java.io.File

/**
 * The helper's link to Android's system services (system_server), and what to do once it is gone.
 *
 * The helper builds its system context once ([ShellEnv.init]) and its AudioManager once ([ShellEnv.audioManager]).
 * When system_server restarts (a soft reboot, a watchdog restart, a system crash) the app is killed and comes back by
 * itself, but the helper lives in adbd's process group as the shell user and keeps running, holding binders of the
 * system_server that no longer exists. Every call after that saw `DeadSystemException` at `AudioManager.getMode`:
 * [CallAudio.audioMode] read -1, the open gate waited for the call to be reported active plus 3 s, the interception
 * API failed, and the call went out on voice_downlink + telephony_tx: 5-12 s before the main phone heard anything,
 * and the client's own voice coming back (Galaxy S23 FE, One UI 8.5, 2026-12-10: system_server restarted at 03:10,
 * every call from 10:51 on). None of that can be rebuilt inside this process, so the helper exits and the app starts
 * a fresh one ([HelperMain] exit code [EXIT_CODE]).
 *
 * Pure decisions ([isDeadSystem], [verdict]) are separate from the probes ([probe], [systemServerPid]) for the tests.
 */
object SystemLink {
    /** The helper's exit status after its system link died: the app restarts it at once, without its back-off. */
    const val EXIT_CODE = 3

    /** How often the watchdog looks while no call runs (a call's START also looks, see [checkNow]). */
    const val WATCH_MS = 10_000L

    private val DEAD_NAMES = setOf("android.os.DeadSystemException", "android.os.DeadSystemRuntimeException")

    /**
     * Whether [t] says system_server is gone: the exception itself, any cause in its chain, or a message that names it
     * (some callers wrap it as `RuntimeException("... DeadSystemException ...")`). A plain `DeadObjectException` is not
     * enough: any app's binder can die, only the system's dying means the helper's context is useless.
     */
    fun isDeadSystem(t: Throwable?): Boolean {
        var c = t
        var depth = 0
        while (c != null && depth < 12) {
            if (c.javaClass.name in DEAD_NAMES) return true
            if (c.message?.contains("DeadSystemException") == true) return true
            if (c.cause === c) break
            c = c.cause
            depth++
        }
        return false
    }

    /** Why the link is dead, or null when it is fine. */
    fun verdict(probeError: Throwable?, startPid: Int?, nowPid: Int?): String? = when {
        isDeadSystem(probeError) -> "Android's system services answered DeadSystemException (${probeError?.javaClass?.simpleName})"
        startPid != null && nowPid != null && startPid != nowPid -> "Android's system restarted (system_server pid $startPid, now $nowPid)"
        else -> null
    }

    /** system_server's pid when the helper started (null where /proc does not show it to the shell). */
    @Volatile var startPid: Int? = null; private set

    @Volatile private var dead: String? = null
    @Volatile private var onDead: ((String) -> Unit)? = null

    /** Reason the link was found dead, null while it is alive. */
    val deadReason: String? get() = dead

    /**
     * Starts watching (once): [onDeadLink] runs once, on the watchdog's thread or the caller of [checkNow] / [report],
     * with the reason. The helper logs it and exits.
     */
    @Synchronized fun watch(onDeadLink: (String) -> Unit) {
        if (onDead != null) return
        onDead = onDeadLink
        startPid = systemServerPid()
        ShellEnv.log("system link: watching (system_server pid ${startPid ?: "unknown"})")
        Thread({
            while (dead == null) {
                try { Thread.sleep(WATCH_MS) } catch (_: InterruptedException) { return@Thread }
                checkNow("watchdog")
            }
        }, "system-link").apply { isDaemon = true }.start()
    }

    /** Looks now (a call's START, the watchdog): true when the link is alive. */
    fun checkNow(by: String): Boolean {
        if (dead != null) return false
        val why = verdict(probe(), startPid, startPid?.let { systemServerPid() })
        if (why != null) fire(why, by)
        return why == null
    }

    /** An error seen anywhere in the helper: true when it showed the system link dead (then [onDead] has run). */
    fun report(t: Throwable?, where: String): Boolean {
        if (!isDeadSystem(t)) return false
        fire("Android's system services answered DeadSystemException (${t?.javaClass?.simpleName})", where)
        return true
    }

    private fun fire(why: String, by: String) {
        val cb = synchronized(this) {
            if (dead != null) return
            dead = why
            onDead
        }
        ShellEnv.log("system link dead ($by): $why")
        cb?.invoke(why)
    }

    /** One cheap call to the audio service through the helper's own binder; the error, or null when it answered. */
    fun probe(): Throwable? = try {
        ShellEnv.audioManager.mode
        null
    } catch (t: Throwable) {
        t
    }

    /** system_server's pid from /proc (the shell is in the readproc group on current Android), null when not visible. */
    fun systemServerPid(): Int? = runCatching {
        File("/proc").listFiles()?.asSequence()
            ?.mapNotNull { d -> d.name.toIntOrNull()?.let { it to d } }
            ?.firstOrNull { (_, d) -> runCatching { cmdline(File(d, "cmdline").readBytes()) == "system_server" }.getOrDefault(false) }
            ?.first
    }.getOrNull()

    /** A /proc cmdline's first argument (NUL-separated). */
    fun cmdline(raw: ByteArray): String {
        val end = raw.indexOf(0.toByte()).let { if (it < 0) raw.size else it }
        return String(raw, 0, end, Charsets.UTF_8).trim()
    }
}
