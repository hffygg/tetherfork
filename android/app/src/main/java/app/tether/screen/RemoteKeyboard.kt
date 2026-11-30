package app.tether.screen

import android.inputmethodservice.InputMethodService
import android.os.Handler
import android.os.Looper
import android.view.Gravity
import android.view.View
import android.view.inputmethod.EditorInfo
import android.widget.TextView
import app.tether.R
import app.tether.core.screen.Up
import org.json.JSONObject
import java.io.DataInputStream
import java.io.DataOutputStream
import java.net.InetAddress
import java.net.Socket

/**
 * The Android phone's keyboard while a client controls it (docs/REMOTE-SCREEN.md): the screen server makes it the
 * keyboard for the session and puts the previous one back at the end. It types nothing by itself. When a text box gets
 * focus it tells the server (which tells the client, whose own keyboard opens: any language, swipe typing, emoji), and
 * it writes into the box what the client types. On the phone it shows one slim line saying so.
 */
class RemoteKeyboard : InputMethodService() {
    private val main = Handler(Looper.getMainLooper())
    @Volatile private var out: DataOutputStream? = null
    @Volatile private var socket: Socket? = null
    @Volatile private var closed = false

    override fun onCreate() {
        super.onCreate()
        Thread({ connect() }, "remote-keyboard").apply { isDaemon = true; start() }
    }

    override fun onDestroy() {
        closed = true
        runCatching { socket?.close() }
        super.onDestroy()
    }

    override fun onCreateInputView(): View = TextView(this).apply {
        text = getString(R.string.screen_keyboard_line); textSize = 13f; gravity = Gravity.CENTER
        setTextColor(getColor(R.color.muted)); setBackgroundColor(getColor(R.color.surface))
        setPadding(0, 24, 0, 24)
    }

    override fun onEvaluateFullscreenMode() = false

    override fun onStartInputView(info: EditorInfo, restarting: Boolean) {
        super.onStartInputView(info, restarting)
        tell("F " + JSONObject().put("type", info.inputType).put("action", info.imeOptions).toString())
    }

    override fun onFinishInputView(finishingInput: Boolean) {
        tell("B")
        super.onFinishInputView(finishingInput)
    }

    private fun tell(m: String) {
        val o = out ?: return
        Thread { runCatching { synchronized(o) { o.writeUTF(m); o.flush() } } }.start()
    }

    /** To the screen server on this phone, with the session's token (it may start a moment after the keyboard). */
    private fun connect() {
        repeat(40) {
            if (closed) return
            val local = ScreenSessions.local ?: run { Thread.sleep(250); return@repeat }
            try {
                val s = Socket(InetAddress.getByName("127.0.0.1"), local.port)
                socket = s
                val o = DataOutputStream(s.getOutputStream())
                o.writeUTF(local.token); o.flush()
                out = o
                val inp = DataInputStream(s.getInputStream())
                while (!closed) {
                    val c = Up.parse(inp.readUTF()) ?: continue
                    main.post { apply(c) }
                }
                return
            } catch (_: Throwable) {
                out = null
                Thread.sleep(250)
            }
        }
    }

    /** One typing command into the focused box. */
    private fun apply(c: Up) {
        val ic = currentInputConnection ?: return
        when (c) {
            is Up.Text -> ic.commitText(c.text, 1)
            is Up.Composing -> ic.setComposingText(c.text, 1)
            Up.FinishComposing -> ic.finishComposingText()
            is Up.Delete -> ic.deleteSurroundingText(c.before, c.after)
            Up.Action -> {
                val action = currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_MASK_ACTION) ?: EditorInfo.IME_ACTION_NONE
                if (action != EditorInfo.IME_ACTION_NONE && action != EditorInfo.IME_ACTION_UNSPECIFIED &&
                    currentInputEditorInfo?.imeOptions?.and(EditorInfo.IME_FLAG_NO_ENTER_ACTION) == 0) ic.performEditorAction(action)
                else ic.commitText("\n", 1)
            }
            else -> Unit
        }
    }
}
