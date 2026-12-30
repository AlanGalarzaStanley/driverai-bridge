package ar.driverai.bridge.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAudioPolicyTest {
    @Test fun hablaEnModoNormal() {
        assertTrue(VoiceAudioPolicy.maySpeak(VoiceAudioPolicy.MODE_NORMAL))
    }

    @Test fun noHablaDuranteUnaLlamadaNiMientrasSuena() {
        assertFalse(VoiceAudioPolicy.maySpeak(VoiceAudioPolicy.MODE_IN_CALL))
        assertFalse(VoiceAudioPolicy.maySpeak(VoiceAudioPolicy.MODE_IN_COMMUNICATION))
        assertFalse(VoiceAudioPolicy.maySpeak(VoiceAudioPolicy.MODE_RINGTONE))
    }

    @Test fun pideFocoTransitorioConAtenuacionYUsoDeNavegacion() {
        assertEquals(3, VoiceAudioPolicy.FOCUS_GAIN_TRANSIENT_MAY_DUCK)
        assertEquals(12, VoiceAudioPolicy.USAGE_ASSISTANCE_NAVIGATION_GUIDANCE)
        assertEquals(1, VoiceAudioPolicy.CONTENT_TYPE_SPEECH)
    }
}
