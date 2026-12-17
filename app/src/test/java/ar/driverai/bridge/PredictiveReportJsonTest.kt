package ar.driverai.bridge

import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DemandLevel
import ar.driverai.bridge.intel.PredictiveReportJson
import ar.driverai.bridge.intel.PredictiveReportMapper
import ar.driverai.bridge.intel.PredictiveReportValidator
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.OffsetDateTime

class PredictiveReportJsonTest {
    private val now = OffsetDateTime.parse("2026-12-14T15:00:00-03:00").toInstant().toEpochMilli()
    private val zones = Cities.AMBA.zones.map { it.id }.toSet()

    private val sample = """
        ```json
        {
          "schema_version": 1,
          "generated_at": "2026-12-14T14:55:00-03:00",
          "valid_until": "2026-12-14T23:59:00-03:00",
          "summary": "Tarde con partido en Núñez",
          "zone_forecasts": [
            {"zone_id": "nunez", "window_start": "2026-12-14T19:00:00-03:00", "window_end": "2026-12-14T22:00:00-03:00",
             "level": "muy_alta", "relative_index": 85, "confidence": "media", "why": "Salida de estadio"}
          ],
          "signals": [
            {"id": "s1", "kind": "partido", "title": "Partido X", "zone_ids": ["nunez"], "venue_id": "monumental",
             "start_at": "2026-12-14T19:00:00-03:00", "end_at": null, "source_type": "confirmado_oficialmente",
             "confidence": "alta", "capacity": 85000, "attendance_estimate": 70000,
             "sources": [{"publisher": "Club X", "url": "https://ejemplo.test/p", "checked_at": "2026-12-14T14:30:00-03:00"}]},
            {"id": "s2", "kind": "show", "title": "Show fantasma", "zone_ids": ["narnia"],
             "start_at": "2026-12-14T21:00:00-03:00", "source_type": "inferencia_ia", "confidence": "alta"},
            {"id": "s3", "kind": "show", "title": "Sin fecha", "zone_ids": ["nunez"], "start_at": "mañana"}
          ],
          "no_data_zones": ["quilmes"],
          "caveats": ["Cambios de horario posibles"]
        }
        ```
    """.trimIndent()

    @Test fun leeElContrato_yDescartaLoQueNoSePuedeLeer() {
        val out = PredictiveReportJson.parse(sample)
        assertNull(out.error)
        val r = out.report!!
        assertEquals(1, r.schemaVersion)
        assertEquals(2, r.signals.size)                       // s3 se descarta por fecha inválida
        assertTrue(out.warnings.any { it.contains("s3") })
        assertEquals(1, r.forecasts.size)
        assertEquals(DemandLevel.MUY_ALTA, r.forecasts[0].level)
        assertEquals(listOf("quilmes"), r.noDataZones)
    }

    @Test fun deExtremoAExtremo_validaYLlegaAlRadar() {
        val r = PredictiveReportJson.parse(sample).report!!
        val v = PredictiveReportValidator.validate(r, now, zones)
        assertTrue(v.usable)
        assertEquals(listOf("s1"), v.signals.map { it.signal.id })
        assertTrue(v.quarantined.any { it.id == "s2" && it.reason == "Zona desconocida." })
        assertEquals(listOf("quilmes"), v.noDataZones)
        val ds = PredictiveReportMapper.toDemandSignals(v, Cities.AMBA, now)
        assertEquals(1, ds.size)
        assertEquals("Club X", ds[0].sourceName)
        assertNotNull(ds[0].volumeDetails)
    }

    @Test fun entradasInvalidas_danError() {
        assertNotNull(PredictiveReportJson.parse("hola, no hay json").error)
        assertNotNull(PredictiveReportJson.parse("""{"signals": []}""").error)                 // sin schema_version
        assertNotNull(PredictiveReportJson.parse("""{"schema_version": 1}""").error)           // sin generated_at
        assertNotNull(PredictiveReportJson.parse("{ roto").error)
    }

    @Test fun urlNoHttps_noSeAceptaComoFuenteConfirmatoria() {
        val raw = """{"schema_version":1,"generated_at":"2026-12-14T14:55:00-03:00",
            "signals":[{"id":"x","kind":"partido","title":"Evento","zone_ids":["nunez"],
            "start_at":"2026-12-14T19:00:00-03:00","source_type":"confirmado_oficialmente",
            "sources":[{"publisher":"Fuente","url":"javascript:alert(1)","checked_at":"2026-12-14T14:30:00-03:00"}]}]}"""
        val parsed = PredictiveReportJson.parse(raw)
        val validated = PredictiveReportValidator.validate(parsed.report!!, now, zones)
        assertTrue(validated.signals.isEmpty())
        assertTrue(validated.quarantined.single().reason.contains("URL HTTPS"))
    }

    @Test fun evidenciaDesconocida_seTrataComoInferenciaDeIA() {
        val out = PredictiveReportJson.parse("""
            {"schema_version":1,"generated_at":"2026-12-14T14:55:00-03:00",
             "signals":[{"id":"x","kind":"otro","title":"T","zone_ids":["nunez"],"start_at":"2026-12-14T19:00:00-03:00","source_type":"rumor"}]}
        """.trimIndent())
        assertEquals("Inferencia de IA", out.report!!.signals[0].evidence.label)
        assertTrue(out.warnings.any { it.contains("desconocido") })
    }
}
