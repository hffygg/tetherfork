package app.tether.helper

import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/**
 * Starts and stops the remote screen's server (app.tether.screen.ScreenServer, docs/REMOTE-SCREEN.md) for the app, as
 * the shell user. The app normally does that over the debugging connection; when the phone runs a hotspot its Wi-Fi is
 * off, so wireless debugging is too, while this helper (started earlier) still runs. Only that one class, from the APK
 * this helper runs from, with arguments of a fixed shape: no shell, nothing else can be started through it.
 */
object ScreenLaunch {
    private const val CLASS = "app.tether.screen.ScreenServer"
    private const val LOG = "/data/local/tmp/tether-screen.log"
    /** port, key, iv down, iv up, width, bit rate, local port, token, keyboard, keyboard before. */
    private val SHAPE = listOf(NUM, HEX, HEX, HEX, NUM, NUM, NUM, HEX, NAME, NAME)
    private val NUM get() = Regex("[0-9]{1,9}")
    private val HEX get() = Regex("[0-9a-f]{8,128}")
    private val NAME get() = Regex("[A-Za-z0-9._/]{3,200}")
    /** Dial-back: the client's addresses (IPv4, comma-separated), its port, its token. */
    private val BACK get() = listOf(Regex("[0-9.,]{7,160}"), NUM, HEX)

    /** Whether [args] fit the server's arguments (with or without the dial-back ones). */
    fun valid(args: List<String>): Boolean {
        val shape = if (args.size == SHAPE.size + 3) SHAPE + BACK else SHAPE
        return args.size == shape.size && args.zip(shape).all { (a, r) -> r.matches(a) }
    }

    /** `{"start": [args]}`, `{"stop": true}` or `{"log": true}`: the answer is `{ok}` or `{err}`, with `log` lines. */
    fun handle(req: JSONObject): JSONObject = runCatching {
        val out = JSONObject()
        when {
            req.has("start") -> {
                val a = req.getJSONArray("start").let { j -> List(j.length()) { j.getString(it) } }
                if (!valid(a)) return JSONObject().put("err", "bad arguments")
                stop()
                val apk = System.getProperty("java.class.path").orEmpty()
                if (!apk.endsWith(".apk")) return JSONObject().put("err", "no apk")
                val pb = ProcessBuilder(listOf("/system/bin/app_process", "/", CLASS) + a)
                    .redirectInput(ProcessBuilder.Redirect.from(File("/dev/null")))
                    .redirectErrorStream(true).redirectOutput(File(LOG))
                pb.environment()["CLASSPATH"] = apk
                val p = pb.start()
                // Reaped when it ends (it ends by itself with its connection).
                Thread({ runCatching { p.waitFor() } }, "screen-wait").apply { isDaemon = true }.start()
                ShellEnv.log("screen server started")
                out.put("ok", true)
            }
            req.optBoolean("stop") -> { stop(); out.put("ok", true) }
            else -> out.put("ok", true)
        }
        if (req.optBoolean("log")) out.put("log", JSONArray(runCatching { File(LOG).readLines().takeLast(25) }.getOrDefault(emptyList())))
        out
    }.getOrElse { JSONObject().put("err", it.toString().take(200)) }

    private fun stop() {
        runCatching {
            ProcessBuilder("/system/bin/pkill", "-f", "app[.]tether[.]screen[.]ScreenServer").redirectErrorStream(true)
                .start().apply { inputStream.readBytes(); waitFor() }
        }
        Thread.sleep(200)
    }
}
