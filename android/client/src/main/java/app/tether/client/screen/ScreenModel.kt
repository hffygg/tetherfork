package app.tether.client.screen

import android.view.KeyEvent
import app.tether.core.screen.ScreenWire
import app.tether.core.screen.Up
import org.json.JSONObject

/** The remote screen's rules on the Android client, without Android (tested): reachability, unlock, the card's state. */
object ScreenModel {
    /** An IPv4 address and its prefix length. */
    data class Net(val ip: String, val prefix: Int)

    private fun ipv4(s: String): Long? {
        val p = s.split('.')
        if (p.size != 4) return null
        var v = 0L
        for (x in p) { val n = x.toIntOrNull() ?: return null; if (n !in 0..255) return null; v = (v shl 8) or n.toLong() }
        return v
    }

    /** Whether [a] and [b] are on the same local network (the shorter of the two prefixes, at least /8). */
    fun sameNetwork(a: Net, b: Net): Boolean {
        val x = ipv4(a.ip) ?: return false; val y = ipv4(b.ip) ?: return false
        val prefix = minOf(a.prefix, b.prefix).coerceIn(8, 32)
        val mask = (0xFFFFFFFFL shl (32 - prefix)) and 0xFFFFFFFFL
        return x and mask == y and mask
    }

    /** The phone's addresses, those on one of [mine] first (they are the ones likely to answer). */
    fun order(phone: List<Net>, mine: List<Net>): List<String> =
        phone.sortedBy { p -> if (mine.any { sameNetwork(it, p) }) 0 else 1 }.map { it.ip }.distinct()

    /** What the Link tab's card says. */
    enum class Card { NOT_CONNECTED, NEEDS_UPDATE, OFF, NO_NETWORK, READY, MAYBE }

    /**
     * [connected]: the link is up; [has]: the phone agreed `x.tether.screen`; [status]: its `status.ext` entry for it;
     * [mine]: this phone's local networks.
     */
    fun card(connected: Boolean, has: Boolean, status: JSONObject?, mine: List<Net>): Card = when {
        !connected -> Card.NOT_CONNECTED
        !has -> Card.NEEDS_UPDATE
        status?.optBoolean(ScreenWire.STATUS_ON, false) != true -> Card.OFF
        else -> {
            val a = status.optJSONArray(ScreenWire.STATUS_ADDRS)
            val phone = (0 until (a?.length() ?: 0)).mapNotNull { i -> a!!.optJSONObject(i)?.let { Net(it.optString("ip"), it.optInt("prefix", 24)) } }
            when {
                phone.isEmpty() -> Card.NO_NETWORK
                phone.any { p -> mine.any { sameNetwork(it, p) } } -> Card.READY
                else -> Card.MAYBE
            }
        }
    }

    /**
     * Unlocking blind (the lock screen is hidden from capture): wake it, swipe up from low on the screen, then the PIN as
     * digit keys and Enter, or a password typed by the phone as key presses and Enter.
     * Each step with the pause after it, in ms.
     */
    /** The picture's quality: how wide (pixels, at most the phone's own) and how many bits a second. */
    enum class Quality(val maxW: Int, val bitRate: Int) {
        /** For a slow or busy network: smaller and lighter. */
        FAST(720, 2_000_000),
        BALANCED(1080, 6_000_000),
        /** The phone's full width, for small text. */
        SHARP(2160, 12_000_000);

        companion object { fun of(name: String?) = entries.firstOrNull { it.name == name } ?: BALANCED }
    }

    /**
     * A pattern as the phone counts it: a line between two dots passes over the dot between them (1→3 over 2), which
     * joins the pattern unless it is in already. Dots 1-9 row by row; [path] in the order the finger met them.
     */
    fun patternDots(path: List<Int>): String {
        val out = ArrayList<Int>()
        for (d in path) {
            if (d in out) continue
            out.lastOrNull()?.let { p ->
                val (r0, c0) = (p - 1) / 3 to (p - 1) % 3; val (r1, c1) = (d - 1) / 3 to (d - 1) % 3
                if ((r0 + r1) % 2 == 0 && (c0 + c1) % 2 == 0) {
                    val mid = (r0 + r1) / 2 * 3 + (c0 + c1) / 2 + 1
                    if (mid !in out) out += mid
                }
            }
            out += d
        }
        return out.joinToString("")
    }

    fun unlock(secret: String, w: Int, h: Int): List<Pair<Up, Long>> {
        val x = w / 2
        val steps = ArrayList<Pair<Up, Long>>()
        steps += Up.Key(KeyEvent.KEYCODE_WAKEUP, false) to 400L
        steps += Up.Touch('d', x, h * 85 / 100) to 15L
        for (i in 1..8) steps += Up.Touch('m', x, h * (85 - i * 6) / 100) to 15L
        steps += Up.Touch('u', x, h * 37 / 100) to 700L
        if (secret.isEmpty()) return steps
        if (secret.all { it in '0'..'9' }) {
            for (d in secret) steps += Up.Key(KeyEvent.KEYCODE_0 + (d - '0'), false) to 60L
            steps += Up.Key(KeyEvent.KEYCODE_ENTER, false) to 0L
        } else {
            // Typed as key presses by the phone, with Enter (a Samsung lock screen takes no other keyboard).
            steps += Up.Password(secret) to 0L
        }
        return steps
    }
}
