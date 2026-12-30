package ar.driverai.bridge

import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.EventImpactRank
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class EventImpactRankTest {
    private val tz = ZoneId.of("America/Argentina/Buenos_Aires")
    private val city = Cities.AMBA
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) =
        LocalDateTime.of(y, m, d, h, min).atZone(tz).toInstant().toEpochMilli()
    private val H = 3_600_000L

    private fun show(
        id: String,
        zone: String,
        start: Long,
        end: Long,
        capacity: Int,
        venueId: String,
        expected: Int? = null,
    ) = DemandSignal(
        id = id,
        kind = SignalKind.EVENTO_SHOW,
        origin = SignalOrigin.API_PUBLICA,
        title = id,
        zoneId = zone,
        startAt = start,
        endAt = end,
        intensity = 0.8,
        confidence = 0.7,
        sourceName = "test",
        fetchedAt = start - H,
        venueId = venueId,
        capacity = capacity,
        expectedAttendance = expected,
    )

    @Test fun movistarArenaGanaAGranRexSiLaSalidaEsParecidaYEstasCerca() {
        val start = at(2026, 12, 30, 21, 0)
        val end = at(2026, 12, 30, 23, 0)
        val now = at(2026, 12, 30, 22, 40)
        val arena = show("arena", "villa_crespo", start, end, 15_000, "movistar_arena")
        val rex = show("rex", "microcentro", start, end, 3_200, "gran_rex")
        val ranked = EventImpactRank.rank(listOf(rex, arena), city, now, "villa_crespo")
        assertEquals("arena", ranked.first().signal.id)
        assertTrue(ranked[0].score > ranked[1].score)
        assertTrue(ranked[0].reason.contains("aforo de referencia"))
    }

    @Test fun unShowChicoQueSaleAhoraPuedeGanarAUnoGrandeQueSaleManana() {
        val now = at(2026, 12, 30, 22, 50)
        val soon = show("flores", "flores", at(2026, 12, 30, 21, 0), at(2026, 12, 30, 23, 0), 1_800, "teatro_flores")
        val later = show("arena", "villa_crespo", at(2026, 12, 31, 21, 0), at(2026, 12, 31, 23, 30), 15_000, "movistar_arena")
        val ranked = EventImpactRank.rank(listOf(later, soon), city, now, "flores")
        assertEquals("flores", ranked.first().signal.id)
    }

    @Test fun laCercaniaATuZonaCambiaElOrden() {
        val start = at(2026, 12, 30, 21, 0)
        val end = at(2026, 12, 30, 23, 0)
        val now = at(2026, 12, 30, 22, 30)
        val boca = show("boca", "la_boca", start, end, 12_000, "bombonera")
        val quilmesShow = show("quilmes", "quilmes", start, end, 12_000, "quilmes_stadium")
        val fromQuilmes = EventImpactRank.rank(listOf(boca, quilmesShow), city, now, "quilmes")
        assertEquals("quilmes", fromQuilmes.first().signal.id)
        val fromBoca = EventImpactRank.rank(listOf(boca, quilmesShow), city, now, "la_boca")
        assertEquals("boca", fromBoca.first().signal.id)
    }

    @Test fun asistenciaPublicadaPesaMasQueSoloElAforo() {
        val start = at(2026, 12, 30, 21, 0)
        val end = at(2026, 12, 30, 23, 0)
        val withAttendance = show("lleno", "villa_crespo", start, end, 15_000, "movistar_arena", expected = 14_000)
        val capacityOnly = show("aforo", "villa_crespo", start, end, 15_000, "movistar_arena")
        assertTrue(EventImpactRank.scaleOf(withAttendance) > EventImpactRank.scaleOf(capacityOnly))
    }

    @Test fun ventanaCerradaQuedaEnCeroYNoInventaEsquinaExacta() {
        val start = at(2026, 12, 30, 18, 0)
        val end = at(2026, 12, 30, 20, 0)
        val now = at(2026, 12, 30, 22, 30)
        val s = show("tarde", "villa_crespo", start, end, 15_000, "movistar_arena")
        val ranked = EventImpactRank.of(s, city, now, "villa_crespo")
        assertEquals(0.0, ranked.score, 1e-9)
        assertTrue(ranked.waitHint!!.contains("Aproximado") || ranked.waitHint!!.contains("aproximado"))
        assertTrue(ranked.reason.contains("ya cerró"))
    }

    @Test fun entradasAgotadasNoSeConviertenEnAsistencia() {
        val start = at(2026, 12, 30, 21, 0)
        val base = show("base", "microcentro", start, start + 2 * H, 3_200, "gran_rex")
        val soldOut = base.copy(id = "agotado", ticketStatus = "agotadas_confirmadas")
        val now = at(2026, 12, 30, 22, 40)
        val a = EventImpactRank.of(base, city, now, "microcentro")
        val b = EventImpactRank.of(soldOut, city, now, "microcentro")
        assertTrue(b.score > a.score)
        assertTrue(b.reason.contains("aforo de referencia"))
        assertTrue(soldOut.expectedAttendance == null && soldOut.reportedAttendance == null)
    }
}
