package ar.driverai.bridge

import ar.driverai.bridge.copilot.ShiftAction
import ar.driverai.bridge.copilot.ShiftCopilot
import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.Contribution
import ar.driverai.bridge.intel.DemandRadar
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.RadarForecast
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import ar.driverai.bridge.intel.ZoneWindow
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.time.LocalDateTime
import java.time.ZoneId

class ShiftCopilotTest {
    private val tz = ZoneId.of("America/Argentina/Buenos_Aires")
    private val city = Cities.AMBA
    private val min = 60_000L
    // Miércoles 11:00: velocidad supuesta 24 km/h (fuera de hora pico).
    private val now = LocalDateTime.of(2026, 11, 25, 11, 0).atZone(tz).toInstant().toEpochMilli()
    private val fmt: (Long) -> String = { t -> val z = java.time.Instant.ofEpochMilli(t).atZone(tz); "%02d:%02d".format(z.hour, z.minute) }

    private fun pattern(p: Double) = Contribution("Patrón de la hora", p, 0.7, SignalOrigin.PATRON_GENERAL)
    private fun event(p: Double) = Contribution("Show en el estadio", p, 0.75, SignalOrigin.API_PUBLICA, "s1", "fuente-test")

    /** Pronóstico sintético: cada zona tiene un índice por franja (función de la franja 0..11). */
    private fun forecast(conf: Double = 0.7, zones: Map<String, (Int) -> Pair<Int, Boolean>>): RadarForecast {
        val ws = zones.flatMap { (id, fn) ->
            (0 until 12).map { i ->
                val (idx, concrete) = fn(i)
                val start = now + i * 30 * min
                ZoneWindow(id, city.zone(id)!!.name, start, start + 30 * min, idx, conf,
                    if (concrete) listOf(pattern(20.0), event(idx - 20.0)) else listOf(pattern(idx.toDouble())))
            }
        }
        return RadarForecast(city.id, now, 30, ws, emptyList(), emptyList())
    }

    @Test fun zonaCercanaMuchoMasAlta_recomiendaMoverseConMotivoYTraslado() {
        val f = forecast(zones = mapOf("palermo" to { _ -> 30 to false }, "villa_crespo" to { _ -> 80 to true }))
        val b = ShiftCopilot.build(f, city, "palermo", now, fmt = fmt)
        assertEquals(ShiftAction.MOVERSE, b.move.action)
        assertEquals("villa_crespo", b.move.targetZoneId)
        assertNotNull(b.move.travel)
        assertTrue(b.move.travel!!.minutes in 3..20)
        assertTrue((b.move.netGainPct ?: 0) >= 15)
        assertTrue(b.move.reasons.any { it.contains("viaje vacío") })
    }

    @Test fun zonaLejana_elViajeVacioSeComeLaVentaja() {
        val f = forecast(zones = mapOf("palermo" to { _ -> 60 to false }, "la_plata" to { _ -> 95 to true }))
        val b = ShiftCopilot.build(f, city, "palermo", now, fmt = fmt)
        assertNotEquals(ShiftAction.MOVERSE, b.move.action)
    }

    @Test fun costoDelTrasladoEnMinutos_puedeVolverQuedarseLaMejorOpcion() {
        val zones = mapOf<String, (Int) -> Pair<Int, Boolean>>("palermo" to { _ -> 50 to false }, "caballito" to { _ -> 75 to true })
        val sinCosto = ShiftCopilot.build(forecast(zones = zones), city, "palermo", now, fmt = fmt)
        assertEquals(ShiftAction.MOVERSE, sinCosto.move.action)
        // Costo por km muy alto contra un $/h bajo: el traslado equivale a muchos minutos de trabajo.
        val conCosto = ShiftCopilot.build(forecast(zones = zones), city, "palermo", now, costPerKm = 2_000.0, referenceGrossPerHour = 6_000.0, fmt = fmt)
        assertNotEquals(ShiftAction.MOVERSE, conCosto.move.action)
    }

    @Test fun sinZonaActual_pideReferenciaYMuestraLaMejor() {
        val f = forecast(zones = mapOf("palermo" to { _ -> 30 to false }, "recoleta" to { _ -> 70 to true }))
        val b = ShiftCopilot.build(f, city, null, now, fmt = fmt)
        assertEquals(ShiftAction.SIN_REFERENCIA, b.move.action)
        assertEquals("recoleta", b.move.targetZoneId)
    }

    @Test fun picoConcretoMasTarde_indicaCuandoSalir() {
        // Núñez sube fuerte desde la franja 6 (3 h después); ahora está igual que Palermo.
        val f = forecast(zones = mapOf(
            "palermo" to { _ -> 40 to false },
            "nunez" to { i -> if (i >= 6) 85 to true else 40 to false },
        ))
        val b = ShiftCopilot.build(f, city, "palermo", now, fmt = fmt)
        assertEquals(ShiftAction.PREPARARSE, b.move.action)
        assertEquals("nunez", b.move.targetZoneId)
        val leave = b.move.leaveAt!!
        assertTrue(leave > now && leave < now + 180 * min)
        assertTrue(b.move.title.contains("salí a Núñez"))
    }

    @Test fun pocaConfianzaYSoloPatron_noRecomiendaTraslados() {
        val f = forecast(conf = 0.3, zones = mapOf("palermo" to { _ -> 40 to false }, "villa_crespo" to { _ -> 70 to false }))
        val b = ShiftCopilot.build(f, city, "palermo", now, fmt = fmt)
        assertEquals(ShiftAction.POCA_EVIDENCIA, b.move.action)
    }

    @Test fun pronosticoReal_conShow_armaMomentosConFuente() {
        val start = now + 3 * 60 * min
        val s = DemandSignal("x", SignalKind.EVENTO_SHOW, SignalOrigin.API_PUBLICA, "Show", "nunez", start, start + 150 * min, 0.8, 0.75, "fuente-test", null, start, "monumental")
        val f = DemandRadar.forecast(city, listOf(s), now, horizonHours = 12)
        val b = ShiftCopilot.build(f, city, "caballito", now, costPerKm = 150.0, referenceGrossPerHour = 12_000.0, fmt = fmt)
        assertTrue(b.moments.any { it.concrete && it.detail.contains("fuente-test") })
        assertTrue(b.bestNow.isNotEmpty())
        assertTrue(b.move.reasons.isNotEmpty())
    }

    @Test fun velocidadSupuesta_horaPicoMasLenta() {
        val pico = LocalDateTime.of(2026, 11, 25, 18, 0).atZone(tz).toInstant().toEpochMilli()
        val noche = LocalDateTime.of(2026, 11, 25, 2, 0).atZone(tz).toInstant().toEpochMilli()
        assertTrue(ShiftCopilot.speedKmh(pico, tz) < ShiftCopilot.speedKmh(now, tz))
        assertTrue(ShiftCopilot.speedKmh(noche, tz) > ShiftCopilot.speedKmh(now, tz))
    }
}
