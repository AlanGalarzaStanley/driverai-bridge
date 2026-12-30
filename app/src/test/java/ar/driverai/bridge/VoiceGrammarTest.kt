package ar.driverai.bridge

import ar.driverai.bridge.copilot.CopilotEngine
import ar.driverai.bridge.copilot.Intent
import ar.driverai.bridge.copilot.VoiceGrammar
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class VoiceGrammarTest {
    @Test fun frasesCortasCaenEnLaIntencionCorrecta() {
        assertEquals(Intent.CONVIENE, CopilotEngine.intentOf("¿conviene?"))
        assertEquals(Intent.DONDE_ESPERAR, CopilotEngine.intentOf("¿dónde me paro?"))
        assertEquals(Intent.POR_HORA, CopilotEngine.intentOf("¿cuánto llevo?"))
    }

    @Test fun laTomeYCobreNoSeGuardanPorVoz() {
        val take = VoiceGrammar.mutationRefusal("la tomé")
        val paid = VoiceGrammar.mutationRefusal("cobré 5400")
        assertNotNull(take)
        assertNotNull(paid)
        assertTrue(take!!.contains("No guardo"))
        assertTrue(paid!!.contains("No guardo"))
        assertNull(VoiceGrammar.mutationRefusal("¿me conviene?"))
    }

    @Test fun loHabladoEsUnaSolaIdeaCorta() {
        assertEquals("No conviene.", VoiceGrammar.speakable("No conviene. Revisá la recogida.\nDatos: tarifa"))
        assertTrue(VoiceGrammar.speakable("a".repeat(200)).length <= 160)
    }
}
