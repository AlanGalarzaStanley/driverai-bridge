package ar.driverai.bridge

import ar.driverai.bridge.copilot.CopilotRemoteRequest
import ar.driverai.bridge.copilot.RemoteCopilotClient
import ar.driverai.bridge.copilot.RemoteCopilotContract
import ar.driverai.bridge.copilot.RemoteCopilotResult
import kotlinx.coroutines.runBlocking
import okhttp3.mockwebserver.MockResponse
import okhttp3.mockwebserver.MockWebServer
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import java.util.concurrent.TimeUnit

/** Contrato del copiloto con IA. Las respuestas son de un servidor de prueba, no de un modelo real. */
class RemoteCopilotTest {
    private lateinit var server: MockWebServer
    private lateinit var client: RemoteCopilotClient

    @Before fun setUp() { server = MockWebServer().apply { start() }; client = RemoteCopilotClient(server.url("/functions/v1/").toString()) }
    @After fun tearDown() { runCatching { server.shutdown() } }

    private val valid = """{"ok":true,"proveedor":"x","modelo":"m","respuesta":{"observados":["Tarifa 9000"],"calculos":["Neto/km 600"],"inferencias":["Puede haber demora"],"recomendacion":"Conviene esperar en Palermo","confianza":"media","fuentes":["Radar local"]}}"""

    @Test fun respuestaValida_seMuestraSeparada() = runBlocking {
        server.enqueue(MockResponse().setBody(valid))
        val r = client.ask(CopilotRemoteRequest(pregunta = "¿Dónde espero?"))
        assertTrue(r is RemoteCopilotResult.Ok)
        val text = RemoteCopilotContract.render((r as RemoteCopilotResult.Ok).answer)
        assertTrue(text.startsWith("Conviene esperar en Palermo (confianza media)"))
        assertTrue(text.contains("Supuestos: Puede haber demora"))
        assertTrue(text.contains("vos decidís"))
        val req = server.takeRequest()
        assertEquals("/functions/v1/driverai-copiloto", req.path)
        assertFalse(req.headers.names().any { it.equals("Authorization", true) })
    }

    @Test fun idDeInstalacion_seEnviaSoloComoCabecera() = runBlocking {
        server.enqueue(MockResponse().setBody(valid))
        val c = RemoteCopilotClient(server.url("/functions/v1/").toString(), installId = { "abc-123" })
        assertTrue(c.ask(CopilotRemoteRequest(pregunta = "x")) is RemoteCopilotResult.Ok)
        val req = server.takeRequest()
        assertEquals("abc-123", req.getHeader("X-DriverAI-Install"))
        assertFalse(req.body.readUtf8().contains("abc-123"))
    }

    @Test fun porDefecto_laIAEstaActivadaConRespaldoLocal() {
        assertTrue(ar.driverai.bridge.engine.DriverSettings().remoteCopilotEnabled)
    }

    @Test fun funcionNoDesplegada_esNoDisponible() = runBlocking {
        server.enqueue(MockResponse().setResponseCode(404))
        val r = client.ask(CopilotRemoteRequest(pregunta = "hola"))
        assertTrue((r as RemoteCopilotResult.Unavailable).reason.contains("no está activado"))
    }

    @Test fun contratoIncumplido_seRechaza() = runBlocking {
        server.enqueue(MockResponse().setBody("""{"ok":true,"respuesta":{"recomendacion":"Andá","confianza":"segura"}}"""))
        assertTrue(client.ask(CopilotRemoteRequest(pregunta = "x")) is RemoteCopilotResult.Unavailable)
        server.enqueue(MockResponse().setBody("""{"ok":true,"respuesta":{"recomendacion":"","confianza":"alta"}}"""))
        assertTrue(client.ask(CopilotRemoteRequest(pregunta = "x")) is RemoteCopilotResult.Unavailable)
        server.enqueue(MockResponse().setBody("no json"))
        assertTrue(client.ask(CopilotRemoteRequest(pregunta = "x")) is RemoteCopilotResult.Unavailable)
        server.enqueue(MockResponse().setBody("""{"ok":false,"error":"sin clave"}"""))
        assertEquals("sin clave", (client.ask(CopilotRemoteRequest(pregunta = "x")) as RemoteCopilotResult.Unavailable).reason)
    }

    @Test fun sinServidor_esNoDisponible() = runBlocking {
        val url = server.url("/").toString(); server.shutdown()
        assertTrue(RemoteCopilotClient(url).ask(CopilotRemoteRequest(pregunta = "x")) is RemoteCopilotResult.Unavailable)
    }

    @Test fun comoVoyHoy_esResumenDeJornada() {
        assertEquals(ar.driverai.bridge.copilot.Intent.RESUMEN_JORNADA, ar.driverai.bridge.copilot.CopilotEngine.intentOf("¿Cómo voy hoy?"))
    }

    @Test fun siLaIaTarda_caeANoDisponibleAntesDe18s() = runBlocking {
        server.enqueue(MockResponse().setBody(valid).setBodyDelay(6, TimeUnit.SECONDS))
        val started = System.currentTimeMillis()
        val r = client.askWithin(CopilotRemoteRequest(pregunta = "x"), budgetMs = 800)
        val elapsed = System.currentTimeMillis() - started
        assertTrue(r is RemoteCopilotResult.Unavailable)
        assertTrue("tardó $elapsed ms", elapsed < 3_000)
        assertEquals("La IA tardó demasiado", (r as RemoteCopilotResult.Unavailable).reason)
    }
}
