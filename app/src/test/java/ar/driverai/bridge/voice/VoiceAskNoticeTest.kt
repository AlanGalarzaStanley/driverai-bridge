package ar.driverai.bridge.voice

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceAskNoticeTest {
    @Test fun avisoDelTurnoTieneAccionDePreguntar() {
        assertEquals(33, VoiceAskNotice.NOTIFICATION_ID)
        assertEquals("Preguntar", VoiceAskNotice.ACTION_LABEL)
        assertTrue(VoiceAskNotice.TEXT.contains("sin abrir"))
    }
}
