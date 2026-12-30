package ar.driverai.bridge

import ar.driverai.bridge.intel.AiReport
import ar.driverai.bridge.intel.Cities
import ar.driverai.bridge.intel.DemandSignal
import ar.driverai.bridge.intel.FlightCruiseIntel
import ar.driverai.bridge.intel.FlightMovement
import ar.driverai.bridge.intel.SignalFactType
import ar.driverai.bridge.intel.SignalKind
import ar.driverai.bridge.intel.SignalOrigin
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class FlightCruiseIntelTest {
    @Test fun ausenciaDeConteoNoSeConvierteEnCero() {
        val missing = FlightCruiseIntel.parseVolume(SignalKind.VUELOS, null)
        assertNull(missing.arrivals)
        assertNull(missing.departures)
        assertEquals(FlightCruiseIntel.Coverage.NO_DISPONIBLE, missing.coverage)
        assertTrue(missing.note.contains("no se toma como cero"))

        val declared = FlightCruiseIntel.parseVolume(SignalKind.VUELOS, "AEP conteo no disponible")
        assertNull(declared.arrivals)
        assertEquals(FlightCruiseIntel.Coverage.NO_DISPONIBLE, declared.coverage)
    }

    @Test fun leeLlegadasYPartidasPublicadasSinInventarPasajeros() {
        val v = FlightCruiseIntel.parseVolume(
            SignalKind.VUELOS,
            "AEP 18 llegadas y 14 partidas entre 22:00-00:00",
        )
        assertEquals(18, v.arrivals)
        assertEquals(14, v.departures)
        assertNull(v.passengers)
        assertEquals("AEP", v.airportOrPort)
        assertEquals("22:00-00:00", v.windowLabel)
        assertEquals(FlightCruiseIntel.Coverage.ESTIMADO, v.coverage)
    }

    @Test fun cruceroNoConvierteBuquesEnPasajeros() {
        val v = FlightCruiseIntel.parseVolume(SignalKind.CRUCERO, "2 arribos de crucero en Quinquela Martín")
        assertEquals(2, v.arrivals)
        assertNull(v.passengers)
        val withPax = FlightCruiseIntel.parseVolume(SignalKind.CRUCERO, "1 arribo, 2800 pasajeros publicados")
        assertEquals(2800, withPax.passengers)
    }

    @Test fun feedAutomaticoQuedaApagadoSinClave() {
        val cfg = FlightCruiseIntel.FeedConfig()
        assertFalse(cfg.canFetch)
        assertTrue(cfg.unavailableReason()!!.contains("licencia o clave"))
        assertTrue(FlightCruiseIntel.FeedConfig(enabled = true, apiKeyPresent = false).unavailableReason()!!.contains("clave"))
        assertTrue(FlightCruiseIntel.FeedConfig(enabled = true, apiKeyPresent = true).canFetch)
    }

    @Test fun fuentesOficialesTienenUrlHttpsCitada() {
        val sources = FlightCruiseIntel.officialSources()
        assertTrue(sources.size >= 3)
        assertTrue(sources.all { it.second.startsWith("https://") })
        assertTrue(sources.any { it.second.contains("aeropuertosargentina.com") })
        assertTrue(sources.any { it.second.contains("administracion-general-de-puertos") })
    }

    @Test fun promptCitaFuentesYProhibeElFalsoCero() {
        val p = AiReport.prompt(Cities.AMBA, 1_767_000_000_000L)
        assertTrue(p.contains(FlightCruiseIntel.AA2000_FLIGHTS))
        assertTrue(p.contains(FlightCruiseIntel.AGP_CRUISES))
        assertTrue(p.contains("nunca cero"))
        assertFalse(p.contains("FLIGHTAWARE_API_KEY"))
    }

    @Test fun lineaVisibleDeclaraFuenteYConteoAusente() {
        val s = DemandSignal(
            id = "eze-1",
            kind = SignalKind.VUELOS,
            origin = SignalOrigin.IA_EXTERNA,
            title = "Arribos Ezeiza",
            zoneId = "ezeiza",
            startAt = 1_767_000_000_000L,
            intensity = 0.6,
            confidence = 0.4,
            sourceName = "IA · Aeropuertos Argentina",
            sourceUrl = FlightCruiseIntel.AA2000_FLIGHTS,
            fetchedAt = 1_767_000_000_000L,
            flightMovement = FlightMovement.ARRIVAL,
            factType = SignalFactType.PROGRAMADO,
        )
        val line = FlightCruiseIntel.displayLine(s)!!
        assertTrue(line.contains("conteo no disponible"))
        assertTrue(line.contains("Aeropuertos Argentina"))
        assertFalse(line.contains("0 llegadas"))
    }
}
