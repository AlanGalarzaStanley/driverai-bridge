package ar.driverai.bridge

import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DayPlanner
import ar.driverai.bridge.intel.DemandRadar
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.PlanEntry
import ar.driverai.bridge.intel.PlanText
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class DayPlanTest {
    private val tz = ZoneId.of("America/Argentina/Buenos_Aires")
    private val city = Cities.AMBA
    private fun at(h: Int, min: Int = 0) = LocalDateTime.of(2026, 11, 25, h, min).atZone(tz).toInstant().toEpochMilli()
    private val min = 60_000L
    private val now = at(10)

    private fun signal(
        id: String, kind: SignalKind, venueId: String?, zoneId: String?, start: Long, end: Long? = null,
        confidence: Double = 0.75, origin: SignalOrigin = SignalOrigin.API_PUBLICA,
    ) = DemandSignal(id, kind, origin, "Evento $id", zoneId, start, end, 0.8, confidence, "fuente-test", null, start, venueId)

    private fun plan(vararg s: DemandSignal): List<PlanEntry> {
        val f = DemandRadar.forecast(city, s.toList(), now, horizonHours = 18)
        return DayPlanner.build(f, city, now)
    }

    private val fmt: (Long) -> String = { t ->
        val z = java.time.Instant.ofEpochMilli(t).atZone(tz); "%02d:%02d".format(z.hour, z.minute)
    }

    @Test fun dosEventos_armanElDiaConHuecos() {
        val s1 = signal("a", SignalKind.EVENTO_SHOW, "monumental", "nunez", at(13, 30))                 // fin estimado 16:00
        val s2 = signal("b", SignalKind.EVENTO_SHOW, "bombonera", "la_boca", at(18, 30), at(21, 0))    // fin oficial 21:00
        val entries = plan(s1, s2)
        assertEquals(listOf("Gap", "Event", "Gap", "Event"), entries.map { it::class.simpleName })

        val e1 = (entries[1] as PlanEntry.Event).item
        assertEquals(DemandRadar.impactWindow(s1).first, e1.positionFrom)
        assertTrue(e1.endEstimated)
        assertEquals(at(16, 0), e1.endAt)
        assertTrue(e1.placeName.contains("Monumental"))
        assertTrue(e1.placeName.contains("Núñez"))
        assertNotNull(e1.peak)
        assertEquals("nunez", e1.peak!!.zoneId)

        val e2 = (entries[3] as PlanEntry.Event).item
        assertFalse(e2.endEstimated)
        assertEquals(at(21, 0), e2.endAt)

        val gap = entries[2] as PlanEntry.Gap
        assertNotNull(gap.best)
        assertTrue(gap.to - gap.from >= DayPlanner.MIN_GAP_MS)
    }

    @Test fun textos_indicanFinEstimadoYOficial() {
        val s1 = signal("a", SignalKind.EVENTO_SHOW, "monumental", "nunez", at(13, 30))
        val s2 = signal("b", SignalKind.EVENTO_SHOW, "bombonera", "la_boca", at(18, 30), at(21, 0))
        val items = plan(s1, s2).filterIsInstance<PlanEntry.Event>().map { it.item }
        assertEquals("Termina ~16:00 (horario estimado)", PlanText.timing(items[0], fmt))
        assertEquals("Termina 21:00", PlanText.timing(items[1], fmt))
        assertTrue(PlanText.action(items[0], fmt).startsWith("Estar posicionado desde "))
        assertTrue(PlanText.confidence(items[0]).contains("fuente-test"))
    }

    @Test fun eventosPasados_seExcluyen() {
        val pasado = signal("p", SignalKind.EVENTO_SHOW, "monumental", "nunez", at(2, 0))   // impacto terminó hace horas
        val entries = plan(pasado)
        assertTrue(entries.none { it is PlanEntry.Event })
    }

    @Test fun paroDeCiudad_esTodaLaCiudadYMarcaMejorZona() {
        val paro = signal("paro", SignalKind.PARO_TRANSPORTE, null, null, at(11), at(19))
        val item = (plan(paro).first { it is PlanEntry.Event } as PlanEntry.Event).item
        assertTrue(item.citywide)
        assertEquals("Toda la ciudad", item.placeName)
        assertTrue(PlanText.action(item, fmt).contains("Mejor zona: "))
    }

    @Test fun duplicados_seQuedaConElDeMayorConfianza() {
        val a = signal("a", SignalKind.EVENTO_SHOW, "monumental", "nunez", at(13, 30), confidence = 0.5)
        val b = signal("b", SignalKind.EVENTO_SHOW, "monumental", "nunez", at(13, 40), confidence = 0.9)
        val items = plan(a, b).filterIsInstance<PlanEntry.Event>()
        assertEquals(1, items.size)
        assertEquals("b", items[0].item.signal.id)
    }

    @Test fun sinSenales_noHayEventos() {
        assertTrue(plan().isEmpty())
    }

    @Test fun finInformadoPorIA_seMarcaSegunInformeIA() {
        val ia = signal("ia", SignalKind.EVENTO_SHOW, "monumental", "nunez", at(13, 30), at(16, 30), origin = SignalOrigin.IA_EXTERNA)
        val item = plan(ia).filterIsInstance<PlanEntry.Event>().first().item
        assertTrue(item.endFromAi)
        assertFalse(item.endEstimated)
        assertEquals("Termina ~16:30 (según informe IA)", PlanText.timing(item, fmt))
    }
}
