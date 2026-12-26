package ar.driverai.bridge

import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.PredictiveReportPrompt
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

class PredictiveReportPromptTest {
    @Test fun generaVentanaDeDoceHorasCatalogoYReglasDeEvidencia() {
        val now = OffsetDateTime.parse("2026-12-16T18:30:00-03:00").toInstant().toEpochMilli()
        val prompt = PredictiveReportPrompt.prompt(Cities.AMBA, now)

        assertTrue(prompt.contains("\"schema_version\": 1"))
        assertTrue(prompt.contains("2026-12-16T18:30:00-03:00"))
        assertTrue(prompt.contains("2026-12-17T06:30:00-03:00"))
        val firstZone = Cities.AMBA.zones.first()
        assertTrue(prompt.contains("- ${firstZone.id}: ${firstZone.name}"))
        assertTrue(prompt.contains("Capacidad de un recinto != asistencia"))
        assertTrue(prompt.contains("URL HTTPS directa válida"))
        assertTrue(prompt.contains("no_data_zones"))
        assertTrue(prompt.contains("DESCUBRIMIENTO EXHAUSTIVO"))
        assertTrue(prompt.contains("campos de polo"))
        assertTrue(prompt.contains("NO lo descartes"))
        assertTrue(prompt.contains("cualquier país"))
    }
}
