package app.tether.client.ext

import app.tether.core.Message
import app.tether.core.T
import app.tether.core.ext.ExtensionSession
import app.tether.core.ext.TetherExtension
import app.tether.core.screen.ScreenWire
import org.json.JSONObject

/**
 * `x.tether.screen` on the Android client (docs/REMOTE-SCREEN.md): asks the Android phone for its remote screen and
 * hands the answer (where to connect, the one-time key) to the viewer. Only this request and its answer use Tether's
 * link; the screen goes over the local network on its own connection.
 */
class ScreenClientExtension : TetherExtension {
    override val id = ScreenWire.EXTENSION
    override val types = setOf(ScreenWire.START, ScreenWire.OFFER, ScreenWire.STOP)

    /** The answer to the last [start]: an offer (`addrs, port, key, ivd, ivu`) or `{err}`. Main thread. */
    @Volatile var onOffer: ((JSONObject) -> Unit)? = null
    @Volatile private var pending: Int? = null

    /** The Android phone's session, when it has the remote screen (an older phone or one without it: null). */
    fun session(sessions: List<ExtensionSession>): ExtensionSession? = sessions.firstOrNull { it.version != null }

    /** Asks for a session; false when the phone does not have the remote screen or the link is down. */
    fun start(s: ExtensionSession, maxW: Int, bitRate: Int, extra: JSONObject? = null): Boolean {
        val body = JSONObject().put("w", maxW).put("bitrate", bitRate)
        extra?.let { e -> e.keys().forEach { body.put(it, e.get(it)) } }
        pending = s.request(ScreenWire.START, body)
        return pending != null
    }

    fun stop(s: ExtensionSession?) { pending = null; s?.send(ScreenWire.STOP) }

    override fun onMessage(session: ExtensionSession, message: Message) {
        if (message.re == null || message.re != pending) return
        pending = null
        val body = if (message.t == T.ERROR) JSONObject().put("err", message.b.optString("code", ScreenWire.Refused.FAILED)) else message.b
        onOffer?.invoke(body)
    }
}
