package app.tether.telecom

import android.telecom.CallAudioState

/**
 * A bridged call (its audio on the client) stays off Bluetooth on this phone.
 *
 * With a Bluetooth speaker, car or headset connected to this phone, Telecom puts every call on it. For a bridged call
 * that is wrong twice over: the far end's voice plays out of that device (the earpiece mute does not reach it), and
 * the device's own microphone goes into the call next to the client's voice, so the far end hears the user twice (the
 * device's mic picks the user up in the room) and the vendor mic mute, made for the phone's own mics, does not reach
 * it. The Bluetooth voice link (SCO) also takes a second or more to come up and moves the call's audio devices under
 * the helper at the start of the call. So while the call's audio is on the client the call goes to the earpiece (a
 * wired headset where one is plugged in), and back to Bluetooth when the call comes back to this phone ("Take the
 * call here", the client's link lost) if it was taken off it here. Only the call's audio route changes: the link to
 * the client is Tether's own Bluetooth connection, not a call audio device, and is not touched.
 */
object BridgedRoute {
    /** What to do now. */
    sealed class Step {
        object Nothing : Step()
        /** Take the call off Bluetooth (to the earpiece or a wired headset). */
        object OffBluetooth : Step()
        /** Put the call back on Bluetooth (it was taken off it for the client). */
        object BackToBluetooth : Step()
    }

    /**
     * [bridged]: the call's audio is on the client (Hub.callOnPhone false) and a call is up; [route] / [mask]: Telecom's
     * current route and supported routes; [tookOff]: this phone took the call off Bluetooth earlier in this call.
     */
    fun decide(bridged: Boolean, route: Int, mask: Int, tookOff: Boolean): Step = when {
        bridged && route == CallAudioState.ROUTE_BLUETOOTH -> Step.OffBluetooth
        !bridged && tookOff && route != CallAudioState.ROUTE_BLUETOOTH && mask and CallAudioState.ROUTE_BLUETOOTH != 0 -> Step.BackToBluetooth
        else -> Step.Nothing
    }
}
