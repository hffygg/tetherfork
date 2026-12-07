package app.tether.client

import android.media.AudioDeviceInfo
import android.media.AudioManager
import android.telecom.CallAudioState
import app.tether.client.calls.AudioPathNotes
import app.tether.client.calls.AudioPathNotes.Effect
import org.junit.Assert.assertEquals
import org.junit.Test

class AudioPathNotesTest {
    @Test fun plainWordsForTheJournal() {
        assertEquals("Bluetooth (call link, SCO)", AudioPathNotes.device(AudioDeviceInfo.TYPE_BLUETOOTH_SCO))
        assertEquals("unknown", AudioPathNotes.device(null))
        assertEquals("loudspeaker", AudioPathNotes.route(CallAudioState.ROUTE_SPEAKER))
        assertEquals("in communication (a VoIP call)", AudioPathNotes.mode(AudioManager.MODE_IN_COMMUNICATION))
        assertEquals(Effect.NONE, AudioPathNotes.effect(available = false, created = false, enabled = null))
        assertEquals(Effect.FAILED, AudioPathNotes.effect(available = true, created = false, enabled = null))
        assertEquals(Effect.ON, AudioPathNotes.effect(available = true, created = true, enabled = true))
        assertEquals(Effect.OFF, AudioPathNotes.effect(available = true, created = true, enabled = false))
        assertEquals("microphone path: 16000 Hz, audio mode in communication (a VoIP call), input built-in mic; " +
            "echo cancelling on, noise suppression none on this phone, gain control off",
            AudioPathNotes.micLine(16000, AudioManager.MODE_IN_COMMUNICATION, AudioDeviceInfo.TYPE_BUILTIN_MIC, Effect.ON, Effect.NONE, Effect.OFF))
    }
}
