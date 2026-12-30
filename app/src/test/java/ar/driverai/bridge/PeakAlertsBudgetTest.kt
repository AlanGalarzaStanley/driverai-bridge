package ar.driverai.bridge

import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DemandRadar
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.PeakAlerts
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class PeakAlertsBudgetTest {
    private val tz = ZoneId.of("America/Argentina/Buenos_Aires")
    private val city = Cities.AMBA
    private fun at(y: Int, m: Int, d: Int, h: Int, min: Int = 0) =
        LocalDateTime.of(y, m, d, h, min).atZone(tz).toInstant().toEpochMilli()

    private fun bocaShow(now: Long) = DemandSignal(
        id = "boca-1",
        kind = SignalKind.EVENTO_DEPORTIVO,
        origin = SignalOrigin.API_PUBLICA,
        title = "Boca vs Racing",
        zoneId = "la_boca",
        startAt = now + 90 * 60_000L,
        endAt = now + 200 * 60_000L,
        intensity = 1.0,
        confidence = 0.8,
        sourceName = "Club Atlético Boca Juniors",
        fetchedAt = now,
        venueId = "bombonera",
        capacity = 57_000,
    )

    private fun peakMoment(forecast: ar.driverai.bridge.intel.RadarForecast): Long {
        val first = forecast.windows
            .filter { it.zoneId == "la_boca" && it.index >= PeakAlerts.MIN_INDEX && it.topReason?.signalId == "boca-1" }
            .minByOrNull { it.slotStart }
        return first!!.slotStart - 20 * 60_000L
    }

    @Test fun avisoDiceQueHacerDondeFuenteYCaducidad() {
        val now = at(2026, 12, 30, 21, 0)
        val f = DemandRadar.forecast(city, listOf(bocaShow(now)), now)
        val t = peakMoment(f)
        val alert = PeakAlerts.due(f, t, PeakAlerts.Budget(), PeakAlerts.Context(city = city, driverZoneId = "la_boca", quietHours = false))
        assertNotNull(alert)
        val text = alert!!.text(t)
        assertTrue(text.contains("Evaluá acercarte"))
        assertTrue(text.contains("Caduca en"))
        assertTrue(text.contains("Fuente:"))
        assertTrue(text.contains("Aproximado") || text.contains("aproximado") || text.contains("Parate"))
        assertFalse(alert.expired(t))
        assertTrue(alert.expired(alert.expiresAt))
        assertTrue(alert.text(alert.expiresAt).contains("vencido"))
    }

    @Test fun noAvisaSiLaVentanaYaCerro() {
        val kickoff = at(2026, 12, 30, 18, 0)
        val s = bocaShow(kickoff).copy(startAt = kickoff, endAt = kickoff + 110 * 60_000L)
        val after = DemandRadar.impactWindow(s).second + 5 * 60_000L
        val f = DemandRadar.forecast(city, listOf(s), after)
        assertNull(PeakAlerts.due(f, after, PeakAlerts.Budget(), PeakAlerts.Context(quietHours = false, city = city)))
    }

    @Test fun presupuestoUnAvisoCada20MinYTope3PorHora() {
        val now = at(2026, 12, 30, 21, 0)
        assertTrue(PeakAlerts.budgetAllows(PeakAlerts.Budget(), now))
        val once = PeakAlerts.Budget(sentAtMs = listOf(now))
        assertFalse(PeakAlerts.budgetAllows(once, now + 10 * 60_000L))
        assertTrue(PeakAlerts.budgetAllows(once, now + 20 * 60_000L))
        val three = PeakAlerts.Budget(sentAtMs = listOf(now, now + 20 * 60_000L, now + 40 * 60_000L))
        assertFalse(PeakAlerts.budgetAllows(three, now + 50 * 60_000L))
        assertTrue(PeakAlerts.budgetAllows(three, now + 61 * 60_000L))
    }

    @Test fun noRepiteLaMismaZonaSinCambioMaterial() {
        val budget = PeakAlerts.Budget(lastZoneId = "la_boca", lastIndex = 70)
        assertFalse(PeakAlerts.materialChange(budget, "la_boca", 74))
        assertTrue(PeakAlerts.materialChange(budget, "la_boca", 80))
        assertTrue(PeakAlerts.materialChange(budget, "palermo", 70))
    }

    @Test fun silencioOfertaEnPantallaYHorarioDeNocheCortanElAviso() {
        val now = at(2026, 12, 30, 21, 0)
        val f = DemandRadar.forecast(city, listOf(bocaShow(now)), now)
        val t = peakMoment(f)
        assertNull(PeakAlerts.due(f, t, PeakAlerts.Budget(), PeakAlerts.Context(silenced = true, quietHours = false, city = city)))
        assertNull(PeakAlerts.due(f, t, PeakAlerts.Budget(), PeakAlerts.Context(offerOnScreen = true, quietHours = false, city = city)))
        val night = at(2026, 12, 30, 2, 0)
        assertTrue(PeakAlerts.isQuietHour(night))
        assertFalse(PeakAlerts.isQuietHour(now))
        val nightForecast = DemandRadar.forecast(city, listOf(bocaShow(night).copy(startAt = night + 30 * 60_000L, endAt = night + 140 * 60_000L)), night)
        assertNull(PeakAlerts.due(nightForecast, night, PeakAlerts.Budget(), PeakAlerts.Context(quietHours = true, city = city)))
    }

    @Test fun zonaLejanaNoDisparaSiHayZonaDelConductor() {
        val now = at(2026, 12, 30, 21, 0)
        val f = DemandRadar.forecast(city, listOf(bocaShow(now)), now)
        val t = peakMoment(f)
        val far = PeakAlerts.due(
            f, t, PeakAlerts.Budget(),
            PeakAlerts.Context(driverZoneId = "la_plata", city = city, quietHours = false),
        )
        val near = PeakAlerts.due(
            f, t, PeakAlerts.Budget(),
            PeakAlerts.Context(driverZoneId = "la_boca", city = city, quietHours = false),
        )
        assertNull("La Plata queda lejos de La Boca para este aviso", far)
        assertNotNull(near)
        assertEquals("la_boca", near!!.zoneId)
    }
}
