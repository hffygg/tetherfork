package app.tether.client.calls

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.telecom.CallAudioState

/**
 * Plain words for the call-audio journal on this phone (problem reports): how Android handles the call's sound here,
 * where it goes, and how long the start took. Only types and states, never device names or addresses.
 */
object AudioPathNotes {
    fun device(type: Int?): String = when (type) {
        null -> "unknown"
        AudioDeviceInfo.TYPE_BUILTIN_EARPIECE -> "earpiece"
        AudioDeviceInfo.TYPE_BUILTIN_SPEAKER -> "loudspeaker"
        AudioDeviceInfo.TYPE_BUILTIN_MIC -> "built-in mic"
        AudioDeviceInfo.TYPE_WIRED_HEADSET -> "wired headset"
        AudioDeviceInfo.TYPE_WIRED_HEADPHONES -> "wired headphones"
        AudioDeviceInfo.TYPE_BLUETOOTH_SCO -> "Bluetooth (call link, SCO)"
        AudioDeviceInfo.TYPE_BLUETOOTH_A2DP -> "Bluetooth (media link, A2DP)"
        AudioDeviceInfo.TYPE_BLE_HEADSET -> "Bluetooth LE headset"
        AudioDeviceInfo.TYPE_BLE_SPEAKER -> "Bluetooth LE speaker"
        AudioDeviceInfo.TYPE_USB_HEADSET -> "USB headset"
        AudioDeviceInfo.TYPE_USB_DEVICE -> "USB device"
        AudioDeviceInfo.TYPE_HEARING_AID -> "hearing aid"
        AudioDeviceInfo.TYPE_TELEPHONY -> "telephony"
        else -> "type $type"
    }

    fun route(r: Int): String = when (r) {
        CallAudioState.ROUTE_EARPIECE -> "earpiece"
        CallAudioState.ROUTE_SPEAKER -> "loudspeaker"
        CallAudioState.ROUTE_BLUETOOTH -> "Bluetooth"
        CallAudioState.ROUTE_WIRED_HEADSET -> "wired headset"
        CallAudioState.ROUTE_STREAMING -> "streaming"
        else -> "route $r"
    }

    fun mode(m: Int?): String = when (m) {
        null -> "unknown"
        AudioManager.MODE_NORMAL -> "normal (not a call)"
        AudioManager.MODE_RINGTONE -> "ringtone"
        AudioManager.MODE_IN_CALL -> "in call"
        AudioManager.MODE_IN_COMMUNICATION -> "in communication (a VoIP call)"
        AudioManager.MODE_CALL_SCREENING -> "call screening"
        else -> "mode $m"
    }

    /** One effect: "on", "off" (created, not enabled), "none on this phone" or "failed". */
    enum class Effect(val word: String) { ON("on"), OFF("off"), NONE("none on this phone"), FAILED("failed") }

    fun effect(available: Boolean, created: Boolean, enabled: Boolean?): Effect = when {
        !available -> Effect.NONE
        !created -> Effect.FAILED
        enabled == true -> Effect.ON
        else -> Effect.OFF
    }

    /** The microphone's line: the audio mode, the input and the three filters Android applies to a call's voice. */
    fun micLine(rate: Int, mode: Int?, input: Int?, aec: Effect, ns: Effect, agc: Effect): String =
        "microphone path: $rate Hz, audio mode ${mode(mode)}, input ${device(input)}; " +
            "echo cancelling ${aec.word}, noise suppression ${ns.word}, gain control ${agc.word}"
}
