package app.tether.ext

import app.tether.TetherApp
import app.tether.core.Message
import app.tether.core.ext.ExtensionHost
import app.tether.core.ext.ExtensionSession
import app.tether.core.ext.TetherExtension
import app.tether.core.screen.ScreenWire
import app.tether.screen.ScreenSessions
import org.json.JSONObject

/**
 * `x.tether.screen` on the Android phone (docs/REMOTE-SCREEN.md): a client asks for the remote screen, this phone
 * starts its screen server and answers with where to connect and a one-time key. The screen itself never goes over
 * Tether's link; a client without this extension (or a phone without it) never sees any of it (protocol §7).
 */
class ScreenExtension(private val app: TetherApp) : TetherExtension {
    override val id = ScreenWire.EXTENSION
    override val types = setOf(ScreenWire.START, ScreenWire.OFFER, ScreenWire.STOP)
    /** The session that started the screen now; its link going down stops it. */
    @Volatile private var owner: ExtensionSession? = null

    override fun start(host: ExtensionHost) {
        Thread({ runCatching { ScreenSessions.repairKeyboard(app) } }, "screen-repair").apply { isDaemon = true; start() }
    }

    override fun status(): JSONObject = ScreenSessions.statusJson(app)

    override fun onMessage(session: ExtensionSession, message: Message) {
        when (message.t) {
            ScreenWire.START -> if (message.id != null) {
                val w = message.b.optInt("w", 1080); val rate = message.b.optInt("bitrate", 6_000_000)
                // Dial-back (newer clients): where this phone's server may connect out to the client.
                val back = ScreenSessions.Back.of(message.b)
                // The debugging connection can take seconds: not on the extension thread.
                Thread({
                    val answer = runCatching { ScreenSessions.start(app, w, rate, back) }.getOrElse { JSONObject().put("err", ScreenWire.Refused.FAILED) }
                    if (!answer.has("err")) owner = session
                    session.reply(message, answer, ScreenWire.OFFER)
                }, "screen-start").apply { isDaemon = true; start() }
            }
            ScreenWire.STOP -> stopFor(session)
        }
    }

    override fun onLink(session: ExtensionSession, up: Boolean) { if (!up) stopFor(session) }

    private fun stopFor(session: ExtensionSession) {
        if (owner != null && owner != session) return
        owner = null
        Thread({ ScreenSessions.stop(app) }, "screen-stop").apply { isDaemon = true; start() }
    }
}
