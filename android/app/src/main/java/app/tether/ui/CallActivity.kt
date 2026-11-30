package app.tether.ui

import android.app.Activity
import android.content.Intent
import android.content.res.ColorStateList
import android.graphics.Typeface
import android.graphics.drawable.GradientDrawable
import android.graphics.drawable.RippleDrawable
import android.os.Build
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.os.PowerManager
import android.telecom.CallAudioState
import android.text.format.DateUtils
import android.view.Gravity
import android.view.HapticFeedbackConstants
import android.view.View
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.GridLayout
import android.widget.ImageView
import android.widget.LinearLayout
import android.widget.TextView
import app.tether.R
import app.tether.TetherApp
import app.tether.core.CallInfo
import app.tether.telecom.CallRegistry
import app.tether.telecom.CallScreen

/**
 * The Android phone's own call screen (Tether is its phone app). Ringing: Decline and Answer (with a call waiting:
 * Hold & answer or End & answer). A call on the phone itself: Mute, the audio route (earpiece, speaker, Bluetooth,
 * headset), Keypad (DTMF, the digits shown), Hold or Swap, End, the SIM choice when Telecom asks for one and the screen
 * going dark at the ear. A call bridged to a client: where its audio is, "Take the call here", Speaker and End.
 *
 * It turns the screen on only for a ringing call's pop-up, and only that once: a call placed from a client never
 * wakes this phone, and the power button and Home leave the screen as on any other app. Over the lock screen it shows
 * a ringing call and a call on this phone itself, not a call whose audio is on a client.
 */
class CallActivity : Activity() {
    private val main = Handler(Looper.getMainLooper())
    private lateinit var title: TextView
    private lateinit var number: TextView
    private lateinit var state: TextView
    private lateinit var second: TextView
    private lateinit var note: LinearLayout
    private lateinit var digits: TextView
    private lateinit var keys: LinearLayout
    private lateinit var actions: LinearLayout
    private var lookedUp: String? = null
    private var lookedUpName: String? = null
    /** What the buttons were built for; they are rebuilt only when it changes (a ripple is not cut twice a second). */
    private var shape = ""
    private var shownCid: String? = null
    private var keypad = false
    private var proximity: PowerManager.WakeLock? = null
    private var started = false
    private val tick = Runnable { refresh() }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val root = LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL; setBackgroundColor(getColor(R.color.background))
            setPadding(dp(24), dp(56), dp(24), dp(32))
        }
        title = TextView(this).apply { textSize = 30f; setTextColor(getColor(R.color.text)); gravity = Gravity.CENTER; setTypeface(typeface, Typeface.BOLD) }
        number = TextView(this).apply { textSize = 16f; setTextColor(getColor(R.color.muted)); gravity = Gravity.CENTER; textDirection = View.TEXT_DIRECTION_LTR }
        state = TextView(this).apply { textSize = 16f; setTextColor(getColor(R.color.muted)); gravity = Gravity.CENTER; setPadding(0, dp(8), 0, dp(8)) }
        second = TextView(this).apply { textSize = 14f; setTextColor(getColor(R.color.muted)); gravity = Gravity.CENTER; setPadding(0, 0, 0, dp(8)) }
        note = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        digits = TextView(this).apply {
            textSize = 24f; setTextColor(getColor(R.color.text)); gravity = Gravity.CENTER; textDirection = View.TEXT_DIRECTION_LTR
            setPadding(0, 0, 0, dp(8))
        }
        keys = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        actions = LinearLayout(this).apply { orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL }
        root.addView(title); root.addView(number); root.addView(state); root.addView(second); root.addView(note)
        root.addView(View(this), LinearLayout.LayoutParams(1, 0, 1f))
        root.addView(digits); root.addView(keys); root.addView(actions)
        setContentView(root)
        handle(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handle(intent)
    }

    private fun handle(i: Intent) {
        val cid = i.getStringExtra("cid")
        when (i.getStringExtra("action")) {
            "answer" -> cid?.let(CallRegistry::answer)
            "decline" -> cid?.let(CallRegistry::reject)
            "end" -> cid?.let(CallRegistry::end)
        }
        if (i.getBooleanExtra("keypad", false)) { keypad = true; shape = "" }
        // Only the ringing call's pop-up (the notification's full-screen intent) and Answer from the lock screen wake
        // the screen. Any other opening comes from a tap on a phone that is already on.
        val wake = i.getBooleanExtra("auto", false) || i.getStringExtra("action") == "answer"
        wakeScreen(wake)
        if (wake) overLockScreen(true)
    }

    // The screen keeps itself current from start to stop, not resume to pause: the proximity sensor's dark screen must
    // not end what turns it dark (Android's own in-call screen releases it in onStop too).
    override fun onStart() { super.onStart(); started = true; CallRegistry.service?.callScreenShown(); refresh() }

    override fun onResume() {
        super.onResume()
        // Woken once: from now on the power button turns the screen off and it stays off. An activity that keeps
        // "turn the screen on" wakes the phone again each time it comes back over the lock screen.
        wakeScreen(false)
    }

    override fun onStop() {
        started = false
        main.removeCallbacks(tick)
        proximity(false)
        super.onStop()
    }

    @Suppress("DEPRECATION")
    private fun wakeScreen(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 27) setTurnScreenOn(on)
        else if (on) window.addFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_TURN_SCREEN_ON)
    }

    /** Over the lock screen only when the call needs this phone: ringing, or its audio on this phone itself. */
    @Suppress("DEPRECATION")
    private fun overLockScreen(on: Boolean) {
        if (Build.VERSION.SDK_INT >= 27) setShowWhenLocked(on)
        else if (on) window.addFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
        else window.clearFlags(WindowManager.LayoutParams.FLAG_SHOW_WHEN_LOCKED)
    }

    private fun hub() = runCatching { (application as TetherApp).hub }.getOrNull()

    private fun refresh() {
        main.removeCallbacks(tick)
        if (!started) return
        val calls = CallRegistry.list()
        val call = CallScreen.main(calls)
        if (call == null) { proximity(false); finish(); return }
        // Opened by the call pop-up and the call is now with a client: the owner chose not to see the phone's screen.
        if (intent?.getBooleanExtra("auto", false) == true && hub()?.showsCallScreen() == false) { finish(); return }
        val other = CallScreen.other(calls, call)
        val onPhone = hub()?.callOnPhone() ?: true
        val audio = CallRegistry.audioNow()
        overLockScreen(call.state == "ringing" || onPhone)
        if (call.cid != shownCid) { shownCid = call.cid; digits.text = ""; if (call.state == "ringing") keypad = false }
        if (call.name == null && call.num.isNotEmpty() && lookedUp != call.num) {
            lookedUp = call.num; lookedUpName = null
            Thread { val n = (application as TetherApp).contacts.nameFor(call.num); main.post { lookedUpName = n } }.start()
        }
        val name = call.name ?: lookedUpName.takeIf { lookedUp == call.num }
        title.text = name ?: if (call.num.isEmpty()) getString(R.string.unknown_caller) else displayNumber(call.num)
        number.text = if (name != null && call.num.isNotEmpty()) displayNumber(call.num) else ""
        number.visibility = if (number.text.isEmpty()) View.GONE else View.VISIBLE
        state.text = stateLine(call, onPhone)
        second.text = other?.let { getString(R.string.call_second, nameOf(it), getString(stateText(it.state))) } ?: ""
        second.visibility = if (other == null) View.GONE else View.VISIBLE
        digits.visibility = if (keypad && digits.text.isNotEmpty()) View.VISIBLE else View.GONE
        val needsSim = CallRegistry.needsAccount(call.cid)
        val now = listOf(call.cid, call.state, call.hold, other?.cid, other?.state, other?.hold, onPhone, keypad, needsSim,
            audio?.route, audio?.mask, audio?.muted).joinToString("|")
        if (now != shape) { shape = now; build(call, other, onPhone, needsSim, audio) }
        proximity(CallScreen.proximity(onPhone, call.state, audio?.route) && !keypad)
        main.postDelayed(tick, 500)
    }

    private fun nameOf(c: CallInfo) = c.name ?: if (c.num.isEmpty()) getString(R.string.unknown_caller) else displayNumber(c.num)

    private fun stateText(s: String) = when (s) {
        "ringing" -> R.string.call_incoming
        "dialing", "connecting" -> R.string.call_outgoing
        "holding" -> R.string.call_holding
        "ended" -> R.string.call_ended
        else -> R.string.call_active
    }

    /** "On call · 1:23", and for a bridged call where its audio is ("on Pixel"). */
    private fun stateLine(c: CallInfo, onPhone: Boolean): String {
        var s = getString(stateText(c.state))
        val since = c.since
        if (c.state == "active" && since != null && since > 0)
            s = DateUtils.formatElapsedTime(((System.currentTimeMillis() - since) / 1000).coerceAtLeast(0))
        if (!onPhone && c.state != "ringing") hub()?.callClientName()?.let { s += " · " + getString(R.string.call_on_client, it) }
        return s
    }

    private fun build(call: CallInfo, other: CallInfo?, onPhone: Boolean, needsSim: Boolean, audio: CallRegistry.AudioNow?) {
        note.removeAllViews(); keys.removeAllViews(); actions.removeAllViews()
        val cid = call.cid
        val end = { roundAction(R.drawable.ic_call_end, getString(R.string.end_call), R.color.bad, null, 72) { CallRegistry.end(cid) } }
        when {
            needsSim -> {
                // A dual-SIM phone with no default SIM for calls: Telecom waits for one.
                note.addView(TextView(this).apply {
                    text = getString(R.string.call_choose_sim); textSize = 15f; setTextColor(getColor(R.color.text)); gravity = Gravity.CENTER
                })
                val sims = runCatching { (application as TetherApp).sims.sims() }.getOrDefault(emptyList())
                for (s in sims) note.addView(pill(s.optString("name"), R.drawable.ic_call) { CallRegistry.selectAccount(cid, s.optInt("sub")) })
                actions.addView(actionRow(end()))
            }
            call.state == "ringing" -> {
                val row = mutableListOf(roundAction(R.drawable.ic_call_end, getString(R.string.decline), R.color.bad, null, 72) { CallRegistry.reject(cid) })
                for (a in CallScreen.answers(call, other)) row += when (a) {
                    CallScreen.Answer.ANSWER -> roundAction(R.drawable.ic_call, getString(R.string.answer), R.color.ok, null, 72) { CallRegistry.answer(cid) }
                    CallScreen.Answer.HOLD_AND_ANSWER -> roundAction(R.drawable.ic_pause, getString(R.string.call_hold_answer), R.color.ok, null, 72) { CallRegistry.answer(cid) }
                    CallScreen.Answer.END_AND_ANSWER -> roundAction(R.drawable.ic_call, getString(R.string.call_end_answer), R.color.warn, null, 72) { CallRegistry.endActiveAndAnswer(cid) }
                }
                actions.addView(actionRow(*row.toTypedArray()))
            }
            !onPhone -> {
                // Bridged to a client: the client has mute, keypad and hold. This phone offers taking the call back,
                // its loudspeaker and End.
                note.addView(pill(getString(R.string.take_here), R.drawable.ic_call) { hub()?.takeCallHere() })
                val speaker = audio?.route == CallAudioState.ROUTE_SPEAKER
                actions.addView(actionRow(roundAction(R.drawable.ic_speaker, getString(R.string.speaker), R.color.accent, speaker) {
                    CallRegistry.speaker(!speaker)
                }))
                actions.addView(actionRow(end()))
            }
            else -> {
                if (keypad) keys.addView(keypad(cid))
                val muted = audio?.muted == true
                val mask = audio?.mask ?: 0
                val route = audio?.route ?: CallScreen.PHONE
                val routeButton = if (CallScreen.cycles(mask)) {
                    val (text, icon) = when (route) {
                        CallAudioState.ROUTE_SPEAKER -> R.string.speaker to R.drawable.ic_speaker
                        CallAudioState.ROUTE_BLUETOOTH -> R.string.call_route_bluetooth to R.drawable.ic_bluetooth
                        CallAudioState.ROUTE_WIRED_HEADSET -> R.string.call_route_headset to R.drawable.ic_headset
                        else -> R.string.call_route_phone to R.drawable.ic_speaker
                    }
                    roundAction(icon, getString(text), R.color.accent, route != CallAudioState.ROUTE_EARPIECE && route != CallScreen.PHONE) {
                        CallRegistry.route(CallScreen.nextRoute(route, mask))
                    }
                } else {
                    val speaker = route == CallAudioState.ROUTE_SPEAKER
                    roundAction(R.drawable.ic_speaker, getString(R.string.speaker), R.color.accent, speaker) { CallRegistry.speaker(!speaker) }
                }
                val row = mutableListOf(
                    roundAction(if (muted) R.drawable.ic_mic_off else R.drawable.ic_mic, getString(R.string.call_mute), R.color.accent, muted) {
                        CallRegistry.mute(!muted)
                    },
                    roundAction(R.drawable.ic_dialpad, getString(if (keypad) R.string.call_keypad_hide else R.string.call_keypad), R.color.accent,
                        keypad, enabled = call.state == "active") { keypad = !keypad; if (!keypad) digits.text = "" },
                    routeButton)
                if (CallScreen.canHold(call, other)) {
                    val held = call.state == "holding"
                    row += roundAction(R.drawable.ic_pause, getString(if (held) R.string.call_resume else R.string.call_hold), R.color.accent, held) {
                        CallRegistry.hold(cid, !held)
                    }
                }
                if (CallScreen.canSwap(call, other)) row += roundAction(R.drawable.ic_pause, getString(R.string.call_swap), R.color.accent, false) {
                    CallRegistry.hold(other!!.cid, false)
                }
                actions.addView(actionRow(*row.toTypedArray()))
                actions.addView(actionRow(end()))
            }
        }
    }

    /** The screen goes dark at the ear ([CallScreen.proximity]); it comes back once the phone leaves the ear. */
    private fun proximity(on: Boolean) {
        val pm = getSystemService(PowerManager::class.java) ?: return
        if (on) {
            if (proximity == null && pm.isWakeLockLevelSupported(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK))
                proximity = pm.newWakeLock(PowerManager.PROXIMITY_SCREEN_OFF_WAKE_LOCK, "Tether:call-proximity").apply { setReferenceCounted(false) }
            // A long call renews it (refresh runs every 500 ms); the timeout only bounds a lock nothing released.
            proximity?.takeIf { !it.isHeld }?.acquire(3 * 60 * 60 * 1000L)
        } else proximity?.takeIf { it.isHeld }?.release(PowerManager.RELEASE_FLAG_WAIT_FOR_NO_PROXIMITY)
    }

    /** Right after a tap: Telecom applies it a moment later. */
    private fun soon() { main.removeCallbacks(tick); shape = ""; main.postDelayed(tick, 200) }

    private fun keypad(cid: String) = GridLayout(this).apply {
        columnCount = 3; layoutDirection = View.LAYOUT_DIRECTION_LTR
        for (k in "123456789*0#") addView(FrameLayout(context).apply {
            background = pressable(getColor(R.color.surface), R.color.text)
            addView(TextView(context).apply { text = k.toString(); textSize = 26f; setTextColor(getColor(R.color.text)); gravity = Gravity.CENTER },
                FrameLayout.LayoutParams(-1, -1))
            contentDescription = k.toString()
            isClickable = true; isFocusable = true
            setOnClickListener {
                performHapticFeedback(HapticFeedbackConstants.KEYBOARD_TAP)
                if (CallRegistry.dtmf(cid, k)) { digits.append(k.toString()); digits.visibility = View.VISIBLE }
            }
        }, GridLayout.LayoutParams().apply { width = dp(68); height = dp(68); setMargins(dp(12), dp(6), dp(12), dp(6)) })
    }

    private fun dp(v: Int) = (v * resources.displayMetrics.density).toInt()

    /** An oval with a ripple confined to it. */
    private fun pressable(fill: Int, rippleId: Int): RippleDrawable {
        val body = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(fill) }
        val mask = GradientDrawable().apply { shape = GradientDrawable.OVAL; setColor(getColor(R.color.text)) }
        return RippleDrawable(ColorStateList.valueOf(getColor(rippleId)).withAlpha(0x33), body, mask)
    }

    /**
     * A round action with its label underneath; the circle and its label are one button. [checked] null: a plain
     * action, filled with [colorId]; true / false: a switch, on filled with the accent, off the dark grey surface.
     */
    private fun roundAction(iconId: Int, text: String, colorId: Int, checked: Boolean?, sizeDp: Int = 64, enabled: Boolean = true,
                            onClick: () -> Unit): LinearLayout {
        val fill = when (checked) { null -> colorId; true -> R.color.accent; false -> R.color.surface }
        val fg = if (checked == false) R.color.text else R.color.background
        val circle = FrameLayout(this).apply {
            background = pressable(getColor(fill), fg)
            addView(ImageView(context).apply { setImageDrawable(getDrawable(iconId)!!.mutate().apply { setTint(getColor(fg)) }) },
                FrameLayout.LayoutParams(dp(sizeDp * 2 / 5), dp(sizeDp * 2 / 5), Gravity.CENTER))
            isDuplicateParentStateEnabled = true   // the ripple follows a press anywhere on the button
        }
        return LinearLayout(this).apply {
            orientation = LinearLayout.VERTICAL; gravity = Gravity.CENTER_HORIZONTAL
            addView(circle, LinearLayout.LayoutParams(dp(sizeDp), dp(sizeDp)))
            addView(TextView(context).apply {
                this.text = text; textSize = 13f; setTextColor(getColor(R.color.muted)); gravity = Gravity.CENTER; maxLines = 2
                importantForAccessibility = View.IMPORTANT_FOR_ACCESSIBILITY_NO
            }, LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(6) })
            contentDescription = text
            isClickable = true; isFocusable = true; isEnabled = enabled
            if (!enabled) alpha = 0.4f
            if (checked != null) accessibilityDelegate = object : View.AccessibilityDelegate() {
                override fun onInitializeAccessibilityNodeInfo(host: View, info: android.view.accessibility.AccessibilityNodeInfo) {
                    super.onInitializeAccessibilityNodeInfo(host, info); info.isCheckable = true; info.isChecked = checked
                }
            }
            setOnClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onClick(); soon() }
        }
    }

    /** Round actions sharing the width, centred, with even margins (a centred row cuts off a child's uneven margin). */
    private fun actionRow(vararg views: View) = LinearLayout(this).apply {
        orientation = LinearLayout.HORIZONTAL; isBaselineAligned = false; gravity = Gravity.CENTER
        views.forEach { addView(it, LinearLayout.LayoutParams(0, -2, 1f).apply { topMargin = dp(8); bottomMargin = dp(8) }) }
    }

    /** A filled accent button with an icon ("Take the call here", a SIM to call with). */
    private fun pill(text: String, iconId: Int, onClick: () -> Unit) = TextView(this).apply {
        this.text = text; textSize = 16f; setTypeface(typeface, Typeface.BOLD); gravity = Gravity.CENTER
        setTextColor(getColor(R.color.background))
        val icon = getDrawable(iconId)!!.mutate().apply { setTint(getColor(R.color.background)); setBounds(0, 0, dp(20), dp(20)) }
        setCompoundDrawablesRelative(icon, null, null, null); compoundDrawablePadding = dp(10)
        val shape = GradientDrawable().apply { cornerRadius = dp(100).toFloat(); setColor(getColor(R.color.accent)) }
        val mask = GradientDrawable().apply { cornerRadius = dp(100).toFloat(); setColor(getColor(R.color.text)) }
        background = RippleDrawable(ColorStateList.valueOf(getColor(R.color.background)).withAlpha(0x33), shape, mask)
        minHeight = dp(52); setPadding(dp(24), dp(12), dp(24), dp(12))
        layoutParams = LinearLayout.LayoutParams(-2, -2).apply { topMargin = dp(16) }
        isClickable = true; isFocusable = true
        setOnClickListener { performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY); onClick(); soon() }
    }
}

/** The number grouped for display by the SIM / network country ("+98 912 345 6789"); unchanged when Android cannot. */
internal fun Activity.displayNumber(n: String): String {
    val tm = getSystemService(android.telephony.TelephonyManager::class.java)
    val iso = (tm?.simCountryIso?.takeIf { it.isNotBlank() } ?: tm?.networkCountryIso?.takeIf { it.isNotBlank() }
        ?: java.util.Locale.getDefault().country).uppercase()
    return android.telephony.PhoneNumberUtils.formatNumber(n, iso) ?: n
}
