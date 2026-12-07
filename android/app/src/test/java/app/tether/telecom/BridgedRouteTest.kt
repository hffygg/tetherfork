package app.tether.telecom

import android.telecom.CallAudioState.ROUTE_BLUETOOTH
import android.telecom.CallAudioState.ROUTE_EARPIECE
import android.telecom.CallAudioState.ROUTE_SPEAKER
import app.tether.telecom.BridgedRoute.Step
import org.junit.Assert.assertEquals
import org.junit.Test

class BridgedRouteTest {
    private val withBt = ROUTE_EARPIECE or ROUTE_SPEAKER or ROUTE_BLUETOOTH

    @Test fun aBridgedCallLeavesBluetooth() {
        assertEquals(Step.OffBluetooth, BridgedRoute.decide(bridged = true, route = ROUTE_BLUETOOTH, mask = withBt, tookOff = false))
        assertEquals(Step.OffBluetooth, BridgedRoute.decide(bridged = true, route = ROUTE_BLUETOOTH, mask = withBt, tookOff = true))
        assertEquals(Step.Nothing, BridgedRoute.decide(bridged = true, route = ROUTE_EARPIECE, mask = withBt, tookOff = true))
    }

    @Test fun backOnThisPhoneItReturnsOnlyWhereItWasTakenOff() {
        assertEquals(Step.BackToBluetooth, BridgedRoute.decide(bridged = false, route = ROUTE_EARPIECE, mask = withBt, tookOff = true))
        // Never moved here: the user's own route on this phone is left alone.
        assertEquals(Step.Nothing, BridgedRoute.decide(bridged = false, route = ROUTE_EARPIECE, mask = withBt, tookOff = false))
        assertEquals(Step.Nothing, BridgedRoute.decide(bridged = false, route = ROUTE_BLUETOOTH, mask = withBt, tookOff = false))
        // The device went away meanwhile: nothing to go back to.
        assertEquals(Step.Nothing, BridgedRoute.decide(bridged = false, route = ROUTE_EARPIECE, mask = ROUTE_EARPIECE or ROUTE_SPEAKER, tookOff = true))
    }
}
