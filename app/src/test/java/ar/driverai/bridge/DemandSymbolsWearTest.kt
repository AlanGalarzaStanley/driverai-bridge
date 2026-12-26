package ar.driverai.bridge

import ar.driverai.bridge.data.VehicleWear
import ar.driverai.bridge.data.WearItem
import ar.driverai.bridge.intel.AlertLevel
import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DemandBoost
import ar.driverai.bridge.intel.DemandLevel
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.DestinationEvents
import ar.driverai.bridge.intel.SignalFacts
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import ar.driverai.bridge.intel.StrikeScope
import ar.driverai.bridge.intel.Symbols
import ar.driverai.bridge.intel.TransportMode
import ar.driverai.bridge.intel.Verification
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class DemandSymbolsWearTest {
    private fun adj(kind: SignalKind, i: Double, c: Double, f: SignalFacts) = DemandBoost.adjust(kind, i, c, f)

    // ---- DemandBoost ----
    @Test fun agotadasOficiales_suben10PuntosYNoSeConfundenConAsistencia() {
        val a = adj(SignalKind.EVENTO_SHOW, 0.30, 0.50, SignalFacts(capacity = 15_000, soldOut = true, verification = Verification.OFFICIAL))
        assertEquals(0.40, a.intensity, 1e-9)
        assertEquals(0.60, a.confidence, 1e-9)
        assertTrue(a.notes.any { it.contains("no equivale a asistencia") })
    }

    @Test fun agotadasSinVerificar_noSubenConfianzaYSeLimitaA40() {
        val a = adj(SignalKind.EVENTO_SHOW, 0.30, 0.80, SignalFacts(capacity = 15_000, soldOut = true, verification = Verification.UNVERIFIED))
        assertEquals(0.40, a.confidence, 1e-9)
        assertEquals(0.30, a.intensity, 1e-9)
    }

    @Test fun asistenciaEsperadaInformada_defineLaEscala() {
        val a = adj(SignalKind.EVENTO_DEPORTIVO, 0.30, 0.60, SignalFacts(expectedAttendance = 60_000, verification = Verification.OFFICIAL))
        assertEquals(60_000 / 85_000.0, a.intensity, 1e-9)
    }

    @Test fun vuelos_comparanContraLaReferenciaDelAeropuerto() {
        assertEquals(0.50, adj(SignalKind.VUELOS, 0.2, 0.6, SignalFacts(arrivals = 18, windowMinutes = 120, airportId = "aep")).intensity, 1e-9)
        assertEquals(0.75, adj(SignalKind.VUELOS, 0.2, 0.6, SignalFacts(arrivals = 36, windowMinutes = 120, airportId = "aep")).intensity, 1e-9)
        assertEquals(0.95, adj(SignalKind.VUELOS, 0.2, 0.6, SignalFacts(arrivals = 400, windowMinutes = 120, airportId = "aep")).intensity, 1e-9)
        assertEquals(0.20, adj(SignalKind.VUELOS, 0.2, 0.6, SignalFacts(arrivals = 18, windowMinutes = 120)).intensity, 1e-9)
    }

    @Test fun crucero_soloSiHayPasajerosPublicados() {
        assertEquals(0.60, adj(SignalKind.CRUCERO, 0.3, 0.6, SignalFacts(cruisePassengers = 3_000)).intensity, 1e-9)
        val sin = adj(SignalKind.CRUCERO, 0.3, 0.6, SignalFacts())
        assertEquals(0.30, sin.intensity, 1e-9)
        assertTrue(sin.notes.any { it.contains("no se convierte") })
    }

    @Test fun paro_segunModoYAlcance() {
        assertEquals(0.90, adj(SignalKind.PARO_TRANSPORTE, 0.5, 0.6, SignalFacts(strikeMode = TransportMode.BUS, strikeScope = StrikeScope.TOTAL)).intensity, 1e-9)
        assertEquals(0.60 * 0.70, adj(SignalKind.PARO_TRANSPORTE, 0.5, 0.6, SignalFacts(strikeMode = TransportMode.SUBWAY, strikeScope = StrikeScope.PARTIAL)).intensity, 1e-9)
        assertEquals(0.50, adj(SignalKind.PARO_TRANSPORTE, 0.5, 0.6, SignalFacts()).intensity, 1e-9)
    }

    @Test fun clima_alertaRojaAvisaRiesgo() {
        assertEquals(0.70, adj(SignalKind.CLIMA, 0.4, 0.6, SignalFacts(alertLevel = AlertLevel.ORANGE)).intensity, 1e-9)
        val rojo = adj(SignalKind.CLIMA, 0.4, 0.6, SignalFacts(alertLevel = AlertLevel.RED))
        assertEquals(0.75, rojo.intensity, 1e-9)
        assertTrue(rojo.notes.any { it.contains("riesgo") })
    }

    @Test fun confianzaNuncaSuperaElTopeDeLaVerificacion() {
        assertEquals(0.90, adj(SignalKind.OTRO, 0.5, 0.99, SignalFacts(verification = Verification.OFFICIAL)).confidence, 1e-9)
        assertEquals(0.70, adj(SignalKind.OTRO, 0.5, 0.99, SignalFacts(verification = Verification.SECONDARY)).confidence, 1e-9)
    }

    // ---- DestinationEvents ----
    private val city = Cities.AMBA
    private val t0 = 1_800_000_000_000L
    private fun show(venue: String) = DemandSignal("s1", SignalKind.EVENTO_SHOW, SignalOrigin.API_PUBLICA, "Show X", city.venue(venue)?.zoneId, t0, null, 0.8, 0.7, "fuente", null, t0, venue)
    private val fmt: (Long) -> String = { "hh:mm" }

    @Test fun viajeQueTerminaCercaDeUnEvento_loDetecta() {
        val arrival = t0 + 150 * 60_000L
        val found = DestinationEvents.near("almagro", arrival, listOf(show("movistar_arena")))
        assertEquals(1, found.size)
        assertTrue(found[0].distanceKm <= DestinationEvents.MAX_KM)
        assertEquals(0, found[0].minutesFromArrival)
        val line = DestinationEvents.line(found, fmt)
        assertNotNull(line)
        assertTrue(line!!.startsWith("Cerca: Show X") && line.contains("termina ~hh:mm"))
    }

    @Test fun lejosOFueraDeVentana_noHayLinea() {
        val arrival = t0 + 150 * 60_000L
        assertTrue(DestinationEvents.near("quilmes", arrival, listOf(show("movistar_arena"))).isEmpty())
        assertTrue(DestinationEvents.near("almagro", t0 + 6 * 3_600_000L, listOf(show("movistar_arena"))).isEmpty())
        assertNull(DestinationEvents.line(emptyList(), fmt))
    }

    // ---- Symbols ----
    @Test fun simbolos_palabraSinEmojis_yNuncaSoloColor() {
        assertEquals("CONVIENE", Symbols.verdictText("CONVIENE", "CONVIENE"))
        assertEquals("NO CONVIENE", Symbols.verdict("NO_CONVIENE"))
        assertEquals("REVISAR", Symbols.verdict("REVISAR"))
        val emoji = Regex("[\\x{1F300}-\\x{1FAFF}\\x{2600}-\\x{27BF}]")
        SignalKind.values().forEach { assertTrue(!emoji.containsMatchIn(Symbols.kind(it))) }
        assertEquals(4, DemandLevel.values().map { Symbols.level(it) }.toSet().size)
        assertEquals(SignalKind.values().size, SignalKind.values().map { Symbols.kind(it) }.toSet().size)
    }

    // ---- VehicleWear ----
    @Test fun desgaste_usaLoQueSeConsumeMasRapido() {
        val item = WearItem("aceite", "Aceite", 100_000.0, 10_000, 12)
        assertEquals(20_000.0, VehicleWear.monthly(item, 2_000.0)!!, 1e-6)
        assertEquals(100_000.0 / 12, VehicleWear.monthly(item, 500.0)!!, 1e-6)
        assertNull(VehicleWear.monthly(WearItem("x", "Sin costo", null, 10_000, 12), 2_000.0))
    }

    @Test fun desgaste_estimaYAvisaQueFaltaCargar() {
        val items = listOf(
            WearItem("aceite", "Aceite", 100_000.0, 10_000, 12),
            WearItem("seguro", "Seguro", 50_000.0, null, 1),
            WearItem("vtv", "VTV", null, null, 12),
        )
        val e = VehicleWear.estimate(items, 2_000.0)
        assertEquals(70_000.0, e.monthlyArs, 1e-6)
        assertEquals(840_000.0, e.annualArs, 1e-6)
        assertEquals(35.0, e.perKmArs!!, 1e-9)
        assertEquals(listOf("VTV"), e.missingCosts)
        assertNull(VehicleWear.estimate(items, 0.0).perKmArs)
        assertFalse(VehicleWear.referenceItems.any { it.costArs != null })
    }
}
