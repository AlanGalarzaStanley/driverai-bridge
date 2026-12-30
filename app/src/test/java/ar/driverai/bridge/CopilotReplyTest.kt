package ar.driverai.bridge

import ar.driverai.bridge.copilot.CopilotRemoteAnswer
import ar.driverai.bridge.copilot.CopilotReply
import ar.driverai.bridge.copilot.RemoteCopilotResult
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class CopilotReplyTest {
    @Test fun loHabladoEsSiempreLaRespuestaLocal() {
        assertEquals("Conviene. 800 pesos por kilómetro.", CopilotReply.spoken("Conviene. 800 pesos por kilómetro."))
    }

    @Test fun siLaIaLlegaATiempoMejoraLaPantalla() {
        val remote = RemoteCopilotResult.Ok(
            CopilotRemoteAnswer(recomendacion = "Quedate en Palermo", confianza = "media"),
            "x", "m",
        )
        val text = CopilotReply.onScreen("Quedate.", remote, remoteEnabled = true)
        assertTrue(text.startsWith("Quedate en Palermo"))
    }

    @Test fun siLaIaFallaQuedaLaLocal() {
        val text = CopilotReply.onScreen("Conviene.", RemoteCopilotResult.Unavailable("sin red"), remoteEnabled = true)
        assertTrue(text.contains("Respuesta local: Conviene."))
        assertEquals("Conviene.", CopilotReply.onScreen("Conviene.", null, remoteEnabled = true))
        assertEquals(4_000L, CopilotReply.REMOTE_BUDGET_MS)
    }
}
