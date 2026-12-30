package ar.driverai.bridge.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class SpeechAskTest {
    @Test fun pideEspanolArgentinoYOffline() {
        assertEquals("es-AR", SpeechAsk.LANGUAGE)
        assertTrue(SpeechAsk.PREFER_OFFLINE)
        assertEquals(3, SpeechAsk.MAX_RESULTS)
        assertEquals("¿Qué querés consultar?", SpeechAsk.PROMPT)
    }
}
