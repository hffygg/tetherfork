package app.tether.client.ui

import android.app.Activity
import android.app.AlertDialog
import android.content.Context
import android.graphics.drawable.GradientDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.text.InputType
import android.view.Gravity
import android.view.KeyEvent
import android.view.MotionEvent
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.View
import android.view.WindowInsets
import android.view.WindowInsetsController
import android.view.inputmethod.BaseInputConnection
import android.view.inputmethod.EditorInfo
import android.view.inputmethod.InputConnection
import android.view.inputmethod.InputMethodManager
import android.widget.CheckBox
import android.widget.EditText
import android.widget.FrameLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import android.widget.Toast
import app.tether.client.R
import app.tether.client.ext.screenExtension
import app.tether.client.screen.PinStore
import app.tether.client.screen.ScreenConnection
import app.tether.client.screen.ScreenModel
import app.tether.client.screen.localNets
import app.tether.core.screen.ScreenGeometry
import app.tether.core.screen.ScreenWire
import app.tether.core.screen.Up
import org.json.JSONObject

/**
 * The remote screen (docs/REMOTE-SCREEN.md): the Android phone's screen, live, with touch, its keys and typing from this
 * phone's own keyboard. It opens with bars above and below (Back, the phone's name, Unlock, full screen; Back, Home,
 * Recents, volume, Power) and switches to full screen with floating bars, hidden by a tap beside the picture.
 *
 * A session lasts while the picture is on screen: it is asked for over Tether's link (`x.tether.screen.start`), runs
 * on its own encrypted connection over the local network, and ends when this screen goes away.
 */
class RemoteScreenActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var root: FrameLayout
    private lateinit var column: LinearLayout
    private lateinit var top: LinearLayout
    private lateinit var subtitle: TextView
    private lateinit var videoBox: FrameLayout
    private lateinit var video: SurfaceView
    private lateinit var keyBar: LinearLayout
    private lateinit var panel: LinearLayout
    private lateinit var pillsTop: LinearLayout
    private lateinit var pillBottom: LinearLayout
    private lateinit var catcher: KeyCatcher
    private var connection: ScreenConnection? = null
    private var realW = 0; private var realH = 0; private var videoW = 0; private var videoH = 0
    private var full = false
    private var pills = true
    private var typing = false
    private var surfaceUp = false
    private val pins by lazy { PinStore(this) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        root = FrameLayout(this).apply { setBackgroundColor(col(R.color.background)) }
        column = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL }

        subtitle = label(getString(R.string.screen_connecting), R.color.muted, 13f).apply { setSingleLine(); setPadding(0, 0, 0, 0) }
        top = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(4), dp(6), dp(4), dp(4))
            addView(iconButton(R.drawable.ic_arrow_back, getString(R.string.back)) { finish() })
            addView(LinearLayout(context).apply {
                orientation = LinearLayout.VERTICAL; setPadding(dp(6), 0, dp(6), 0)
                addView(label(phoneName(), size = 17f, bold = true).apply { setSingleLine(); setPadding(0, 0, 0, 0) })
                addView(subtitle)
            }, LinearLayout.LayoutParams(0, -2, 1f))
            addView(iconButton(R.drawable.ic_lock_open, getString(R.string.screen_unlock), onLong = { unlockDialog() }) { unlock() })
            addView(iconButton(R.drawable.ic_fullscreen, getString(R.string.screen_full)) { setFull(true) })
        }
        column.addView(top)

        video = SurfaceView(this).apply {
            holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(h: SurfaceHolder) { surfaceUp = true; startSession() }
                override fun surfaceChanged(h: SurfaceHolder, f: Int, w: Int, hh: Int) {}
                override fun surfaceDestroyed(h: SurfaceHolder) { surfaceUp = false; stopSession() }
            })
            setOnTouchListener { v, e -> touch(v, e); true }
            contentDescription = getString(R.string.screen_title)
        }
        videoBox = FrameLayout(this).apply {
            addView(video, FrameLayout.LayoutParams(-1, -1, Gravity.CENTER))
            // Beside the picture: in full screen a tap shows or hides the floating bars.
            setOnClickListener { if (full) { pills = !pills; layoutMode() } }
            addOnLayoutChangeListener { _, _, _, _, _, _, _, _, _ -> fitVideo() }
        }
        column.addView(videoBox, LinearLayout.LayoutParams(-1, 0, 1f))

        keyBar = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; setPadding(dp(4), dp(6), dp(4), dp(8)); setBackgroundColor(col(R.color.surface))
            for ((icon, text, code) in keys()) addView(key(icon, getString(text)) { send(Up.Key(code, false)) }, LinearLayout.LayoutParams(0, -2, 1f))
        }
        column.addView(keyBar)
        root.addView(column, FrameLayout.LayoutParams(-1, -1))

        // Full screen: the same buttons on two floating bars.
        pillsTop = LinearLayout(this).apply {
            orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(12), dp(12), dp(12), 0)
            addView(pill(iconButton(R.drawable.ic_arrow_back, getString(R.string.back)) { finish() },
                label(phoneName(), size = 14f).apply { setSingleLine(); setPadding(0, 0, dp(12), 0) }))
            addView(View(context), LinearLayout.LayoutParams(0, 1, 1f))
            addView(pill(iconButton(R.drawable.ic_lock_open, getString(R.string.screen_unlock), onLong = { unlockDialog() }) { unlock() },
                iconButton(R.drawable.ic_fullscreen_exit, getString(R.string.screen_full_exit)) { setFull(false) }))
        }
        root.addView(pillsTop, FrameLayout.LayoutParams(-1, -2, Gravity.TOP))
        pillBottom = pill(*keys().map { (icon, text, code) -> iconButton(icon, getString(text)) { send(Up.Key(code, false)) } }.toTypedArray())
        root.addView(pillBottom, FrameLayout.LayoutParams(-2, -2, Gravity.BOTTOM or Gravity.CENTER_HORIZONTAL).apply { bottomMargin = dp(20) })

        panel = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setPadding(dp(28), dp(24), dp(28), dp(24))
            setBackgroundColor(col(R.color.background)); visibility = View.GONE; isClickable = true
        }
        root.addView(panel, FrameLayout.LayoutParams(-1, -1).apply { topMargin = dp(64) })

        catcher = KeyCatcher(this)
        root.addView(catcher, FrameLayout.LayoutParams(1, 1))

        setContentView(root)
        fitSystemBars(root)
        layoutMode()
        screenExtension.onOffer = { o -> main.post { onOffer(o) } }
        // Said at once, without waiting for the picture's surface.
        blocked()?.let(::problem)
    }

    override fun onDestroy() {
        screenExtension.onOffer = null
        stopSession()
        super.onDestroy()
    }

    private fun phoneName() = app.identity.peerName ?: getString(R.string.android_phone)

    private fun keys() = listOf(
        Triple(R.drawable.ic_arrow_back, R.string.screen_key_back, KeyEvent.KEYCODE_BACK),
        Triple(R.drawable.ic_home, R.string.screen_key_home, KeyEvent.KEYCODE_HOME),
        Triple(R.drawable.ic_recents, R.string.screen_key_recents, KeyEvent.KEYCODE_APP_SWITCH),
        Triple(R.drawable.ic_volume_down, R.string.screen_key_vol_down, KeyEvent.KEYCODE_VOLUME_DOWN),
        Triple(R.drawable.ic_volume_up, R.string.screen_key_vol_up, KeyEvent.KEYCODE_VOLUME_UP),
        Triple(R.drawable.ic_power, R.string.screen_key_power, KeyEvent.KEYCODE_POWER),
    )

    // ------------------------------------------------------------------ the session

    /** What stops a session before it is asked for: no link, or an Android phone without the remote screen. */
    private fun blocked(): String? = when {
        !app.link.isConnected -> getString(R.string.screen_err_not_connected)
        screenExtension.session(app.extensions.sessions(screenExtension)) == null -> getString(R.string.screen_err_update)
        else -> null
    }

    /** The Android phone's answer can take a while (it starts its server over its debugging connection), not forever. */
    private val noAnswer = Runnable {
        app.journal.add("remote screen: no answer from the Android phone")
        screenExtension.stop(screenExtension.session(app.extensions.sessions(screenExtension)))
        problem(getString(R.string.screen_err_no_answer))
    }

    /** Connected but nothing to show: said instead of a black screen. */
    private val noPicture = Runnable {
        app.journal.add("remote screen: connected, but no picture")
        problem(getString(R.string.screen_err_no_picture))
    }

    private fun startSession() {
        blocked()?.let { problem(it); return }
        if (!surfaceUp || connection != null) return
        val s = screenExtension.session(app.extensions.sessions(screenExtension))
        when {
            s == null -> problem(getString(R.string.screen_err_update))
            else -> {
                hidePanel()
                subtitle.text = getString(R.string.screen_connecting)
                app.journal.add("remote screen: asked the Android phone")
                if (!screenExtension.start(s, 1080, 6_000_000)) problem(getString(R.string.screen_err_not_connected))
                else { main.removeCallbacks(noAnswer); main.postDelayed(noAnswer, OFFER_WAIT_MS) }
            }
        }
    }

    private fun stopSession() {
        main.removeCallbacks(noAnswer); main.removeCallbacks(noPicture)
        connection?.close(); connection = null
        screenExtension.stop(screenExtension.session(app.extensions.sessions(screenExtension)))
        hideKeyboard()
    }

    private fun onOffer(o: JSONObject) {
        main.removeCallbacks(noAnswer)
        if (!surfaceUp || isFinishing) return
        app.journal.add("remote screen: answer: " + o.optString("err").ifEmpty { "offer, ${o.optJSONArray("addrs")?.length() ?: 0} address(es)" })
        o.optString("err").takeIf { it.isNotEmpty() }?.let { err ->
            problem(getString(when (err) {
                ScreenWire.Refused.OFF -> R.string.screen_err_off
                ScreenWire.Refused.NO_ADB -> R.string.screen_err_no_adb
                ScreenWire.Refused.NO_NETWORK -> R.string.screen_err_no_network
                else -> R.string.screen_err_failed
            }))
            return
        }
        val keys = ScreenConnection.keysOf(o) ?: return problem(getString(R.string.screen_err_failed))
        val a = o.optJSONArray("addrs")
        val phone = (0 until (a?.length() ?: 0)).map { ScreenModel.Net(a!!.optString(it), 32) }
        val addrs = ScreenModel.order(phone, localNets())
        connection = ScreenConnection(addrs, o.optInt("port"), keys, video.holder.surface, object : ScreenConnection.Listener {
            override fun onSize(realW: Int, realH: Int, w: Int, h: Int) = main.post {
                this@RemoteScreenActivity.realW = realW; this@RemoteScreenActivity.realH = realH; videoW = w; videoH = h
                video.holder.setFixedSize(w, h)
                subtitle.text = getString(R.string.screen_live)
                fitVideo()
                app.journal.add("remote screen: phone screen ${realW}x$realH, video ${w}x$h")
                main.removeCallbacks(noPicture); main.postDelayed(noPicture, PICTURE_WAIT_MS)
            }.let { }
            override fun onConnected(addr: String) = main.post { app.journal.add("remote screen: connected") }.let { }
            override fun onPicture() = main.post {
                main.removeCallbacks(noPicture)
                app.journal.add("remote screen: first picture")
            }.let { }
            override fun onFocus(type: Int, action: Int) = main.post { showKeyboard(type, action) }.let { }
            override fun onBlur() = main.post { hideKeyboard() }.let { }
            override fun onEnd(error: String?) = main.post {
                connection = null
                main.removeCallbacks(noPicture)
                app.journal.add("remote screen: ended" + (error?.let { ": ${it.take(120)}" } ?: ""))
                if (isFinishing || error == null) return@post
                hideKeyboard()
                if (error == ScreenConnection.UNREACHABLE) unreachable() else problem(getString(R.string.screen_err_ended))
            }.let { }
        }).also { it.start() }
    }

    private fun send(u: Up) = connection?.send(u)

    private fun touch(v: View, e: MotionEvent) {
        if (realW == 0) return
        val p = ScreenGeometry.toPhone(e.x, e.y, v.width, v.height, realW, realH) ?: return
        val action = when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> 'd'; MotionEvent.ACTION_MOVE -> 'm'
            MotionEvent.ACTION_UP, MotionEvent.ACTION_CANCEL -> 'u'; else -> return
        }
        send(Up.Touch(action, p.first, p.second))
    }

    // ------------------------------------------------------------------ layout: C (bars) and D (full screen)

    private fun setFull(on: Boolean) { full = on; pills = true; layoutMode() }

    private fun layoutMode() {
        top.visibility = if (full) View.GONE else View.VISIBLE
        keyBar.visibility = if (full) View.GONE else View.VISIBLE
        pillsTop.visibility = if (full && pills) View.VISIBLE else View.GONE
        pillBottom.visibility = if (full && pills) View.VISIBLE else View.GONE
        if (Build.VERSION.SDK_INT >= 30) window.insetsController?.let { c ->
            if (full) { c.systemBarsBehavior = WindowInsetsController.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE; c.hide(WindowInsets.Type.systemBars()) }
            else c.show(WindowInsets.Type.systemBars())
        }
        videoBox.post { fitVideo() }
    }

    /** The picture as large as the box allows, the phone's shape kept, centred. */
    private fun fitVideo() {
        val bw = videoBox.width - dp(if (full) 0 else 16); val bh = videoBox.height - dp(if (full) 0 else 16)
        if (bw <= 0 || bh <= 0) return
        val rw = if (realW > 0) realW else 9; val rh = if (realH > 0) realH else 19
        val scale = minOf(bw.toFloat() / rw, bh.toFloat() / rh)
        val w = (rw * scale).toInt(); val h = (rh * scale).toInt()
        val lp = video.layoutParams as FrameLayout.LayoutParams
        if (lp.width != w || lp.height != h) { lp.width = w; lp.height = h; lp.gravity = Gravity.CENTER; video.layoutParams = lp }
    }

    // ------------------------------------------------------------------ problems

    private fun hidePanel() { panel.visibility = View.GONE }

    private fun problem(text: String) {
        subtitle.text = text
        panel.removeAllViews()
        panel.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        panel.addView(label(text, size = 16f).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER })
        panel.addView(button(getString(R.string.screen_try_again), Look.OUTLINED) { hidePanel(); startSession() }.apply {
            (layoutParams as LinearLayout.LayoutParams).topMargin = dp(20)
        })
        panel.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        panel.visibility = View.VISIBLE
    }

    /** The phones are not on a network they share: say so, and offer the Android phone's hotspot. */
    private fun unreachable() {
        subtitle.text = getString(R.string.screen_unreachable_title)
        panel.removeAllViews()
        panel.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        panel.addView(ImageView(this).apply {
            setImageDrawable(icon(R.drawable.ic_link_network, R.color.warn, 34)); scaleType = ImageView.ScaleType.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(col(R.color.surface)) }
        }, LinearLayout.LayoutParams(dp(72), dp(72)).apply { gravity = Gravity.CENTER_HORIZONTAL; bottomMargin = dp(12) })
        panel.addView(label(getString(R.string.screen_unreachable_title), size = 19f, bold = true).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER })
        panel.addView(label(getString(R.string.screen_unreachable_text), R.color.muted, 14f).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER })
        panel.addView(button(getString(R.string.screen_hotspot_on)) {
            app.state.setNet("hotspot", true)
            Toast.makeText(this, R.string.screen_hotspot_join, Toast.LENGTH_LONG).show()
        }.apply { layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(18) } })
        panel.addView(label(getString(R.string.screen_hotspot_join), R.color.muted, 13f).apply { gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER })
        panel.addView(button(getString(R.string.screen_try_again), Look.OUTLINED) { hidePanel(); startSession() }.apply {
            layoutParams = LinearLayout.LayoutParams(-1, -2).apply { topMargin = dp(8) }
        })
        panel.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        panel.visibility = View.VISIBLE
    }

    // ------------------------------------------------------------------ unlock

    /** One tap with a remembered PIN; else (and on a long press) the PIN sheet. */
    private fun unlock() {
        val saved = pins.load()
        if (saved != null) runUnlock(saved) else unlockDialog()
    }

    private fun unlockDialog() {
        val pin = EditText(this).apply {
            hint = getString(R.string.screen_pin_hint); inputType = InputType.TYPE_CLASS_TEXT or InputType.TYPE_TEXT_VARIATION_PASSWORD
            textSize = 20f; setTextColor(col(R.color.text)); setHintTextColor(col(R.color.muted)); setSingleLine()
        }
        val remember = CheckBox(this).apply { text = getString(R.string.screen_pin_remember); isChecked = pins.has; setTextColor(col(R.color.text)) }
        val box = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; setPadding(dp(20), dp(8), dp(20), 0)
            addView(label(getString(R.string.screen_unlock_text), R.color.muted, 14f))
            addView(pin); addView(remember)
            addView(label(getString(R.string.screen_pin_remember_note), R.color.muted, 12f))
        }
        AlertDialog.Builder(this).setTitle(getString(R.string.screen_unlock_title, phoneName())).setView(box)
            .setPositiveButton(R.string.screen_unlock) { _, _ ->
                val secret = pin.text.toString()
                if (remember.isChecked && secret.isNotEmpty()) pins.save(secret) else if (!remember.isChecked) pins.forget()
                runUnlock(secret)
            }
            .setNegativeButton(android.R.string.cancel, null)
            .apply { if (pins.has) setNeutralButton(R.string.screen_pin_forget) { _, _ -> pins.forget() } }
            .show()
    }

    private fun runUnlock(secret: String) {
        if (connection == null || realW == 0) return
        Toast.makeText(this, R.string.screen_unlocking, Toast.LENGTH_SHORT).show()
        val steps = ScreenModel.unlock(secret, realW, realH)
        Thread({ for ((u, pause) in steps) { send(u); if (pause > 0) Thread.sleep(pause) } }, "screen-unlock").start()
    }

    // ------------------------------------------------------------------ typing

    private var focusType = InputType.TYPE_CLASS_TEXT
    private var focusAction = EditorInfo.IME_ACTION_NONE

    private fun showKeyboard(type: Int, action: Int) {
        focusType = if (type == InputType.TYPE_NULL) InputType.TYPE_CLASS_TEXT else type
        focusAction = action
        typing = true
        subtitle.text = getString(R.string.screen_typing)
        catcher.requestFocus()
        val imm = getSystemService(InputMethodManager::class.java)
        imm.restartInput(catcher)
        imm.showSoftInput(catcher, 0)
    }

    private fun hideKeyboard() {
        if (!typing) return
        typing = false
        if (connection != null) subtitle.text = getString(R.string.screen_live)
        getSystemService(InputMethodManager::class.java).hideSoftInputFromWindow(catcher.windowToken, 0)
    }

    /**
     * Holds this phone's keyboard while a text box on the Android phone has focus: whatever the keyboard does (letters,
     * words, composing in any language, Backspace, the action key) goes to that box through Tether's keyboard there.
     */
    private inner class KeyCatcher(ctx: Context) : View(ctx) {
        init { isFocusable = true; isFocusableInTouchMode = true }
        override fun onCheckIsTextEditor() = true
        override fun onCreateInputConnection(out: EditorInfo): InputConnection {
            out.inputType = focusType
            out.imeOptions = (focusAction and EditorInfo.IME_MASK_ACTION) or EditorInfo.IME_FLAG_NO_EXTRACT_UI or EditorInfo.IME_FLAG_NO_FULLSCREEN
            return object : BaseInputConnection(this, false) {
                // Nothing is kept here: the text lives in the box on the Android phone.
                override fun commitText(text: CharSequence?, pos: Int): Boolean { text?.toString()?.let { if (it.isNotEmpty()) send(Up.Text(it)) }; return true }
                override fun setComposingText(text: CharSequence?, pos: Int): Boolean { send(Up.Composing(text?.toString().orEmpty())); return true }
                override fun finishComposingText(): Boolean { send(Up.FinishComposing); return true }
                override fun deleteSurroundingText(before: Int, after: Int): Boolean { send(Up.Delete(before, after)); return true }
                override fun performEditorAction(action: Int): Boolean { send(Up.Action); return true }
                override fun sendKeyEvent(e: KeyEvent): Boolean {
                    if (e.action != KeyEvent.ACTION_DOWN) return true
                    when (e.keyCode) {
                        KeyEvent.KEYCODE_DEL -> send(Up.Delete(1, 0))
                        KeyEvent.KEYCODE_FORWARD_DEL -> send(Up.Delete(0, 1))
                        KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER -> send(Up.Action)
                        else -> e.unicodeChar.takeIf { it > 0 }?.let { send(Up.Text(String(Character.toChars(it)))) }
                    }
                    return true
                }
            }
        }
    }

    // ------------------------------------------------------------------ small views

    /** A key of the bottom bar: its icon in a circle and its name. */
    private fun key(iconId: Int, text: String, onClick: () -> Unit) = LinearLayout(this).apply {
        orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
        addView(ImageView(context).apply {
            setImageDrawable(icon(iconId, R.color.text, 20)); scaleType = ImageView.ScaleType.CENTER
            background = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(col(R.color.background)) }
        }, LinearLayout.LayoutParams(dp(40), dp(40)))
        addView(label(text, R.color.muted, 11f).apply {
            setPadding(0, dp(2), 0, 0); setSingleLine(); gravity = Gravity.CENTER; textAlignment = View.TEXT_ALIGNMENT_CENTER
        }, LinearLayout.LayoutParams(-1, -2))
        contentDescription = text; isClickable = true; isFocusable = true
        background = android.graphics.drawable.RippleDrawable(android.content.res.ColorStateList.valueOf(col(R.color.text)).withAlpha(0x22), null, null)
        setOnClickListener { performHapticFeedback(android.view.HapticFeedbackConstants.VIRTUAL_KEY); onClick() }
    }

    /** A floating bar for full screen: rounded, the surface colour a little see-through. */
    private fun pill(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; gravity = Gravity.CENTER_VERTICAL; setPadding(dp(6), dp(2), dp(6), dp(2))
        background = GradientDrawable().apply { cornerRadius = dp(28).toFloat(); setColor(col(R.color.surface)); alpha = 225 }
        views.forEach { addView(it) }
    }
}

/** How long the Android phone may take to start its screen (two launch tries over its debugging connection, then the wait for its server). */
private const val OFFER_WAIT_MS = 45_000L
/** After the picture's size, how long the first picture may take. */
private const val PICTURE_WAIT_MS = 10_000L
