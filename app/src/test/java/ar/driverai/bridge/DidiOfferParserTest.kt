package ar.driverai.bridge

import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.DidiOfferParser
import ar.driverai.bridge.engine.OfferTextParser.Recognition
import ar.driverai.bridge.engine.RidePlatform
import ar.driverai.bridge.ui.OfferCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures sintéticas de DiDi Conductor.
 *
 * **NO VALIDADAS con pantallas reales.** Armadas con ayuda pública y tutoriales
 * (tarifa, recogida, viaje, botón Aceptar, pago, multiplicador). No sirven para
 * marcar `RidePlatform.DIDI.verified = true`.
 */
class DidiOfferParserTest {
    private fun p(vararg f: String, src: DataSource = DataSource.ACCESSIBILITY) =
        DidiOfferParser.parse(f.toList(), src)

    @Test fun fixturePublica_tarifaRecogidaViajeYAceptar() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p(
            "DiDi Express",
            "Alerta de viaje",
            "$ 8.750",
            "1.2x",
            "Punto de encuentro",
            "A 5 min (1,8 km)",
            "Destino",
            "Viaje 22 min (8,4 km)",
            "Efectivo",
            "Aceptar",
        )
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals(8750.0, r.offer.fare.value!!, 0.0)
        assertEquals(1.8, r.offer.pickupKm.value!!, 1e-9)
        assertEquals(5.0, r.offer.pickupMin.value!!, 0.0)
        assertEquals(8.4, r.offer.tripKm.value!!, 1e-9)
        assertEquals(22.0, r.offer.tripMin.value!!, 0.0)
        assertTrue(r.notes.any { it.contains("NO VALIDADAS") })
        assertTrue(r.notes.any { it.contains("efectivo") })
        assertFalse(RidePlatform.DIDI.verified)
    }

    @Test fun distanciaAntesQueTiempo_sigueSiendoOferta() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p("DiDi Express", "Nueva solicitud", "Recogida 2,3 km · 6 min", "Destino 11,5 km · 27 min", "ARS 9.900", "Aceptar")
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals(9900.0, r.offer.fare.value!!, 0.0)
        assertEquals(11.5, r.offer.tripKm.value!!, 1e-9)
        assertEquals(2.3, r.offer.pickupKm.value!!, 1e-9)
    }

    @Test fun poneTuPrecio_conVariosImportes_quedaEnRevisar() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p("DiDi", "Poné tu precio", "$ 7.200", "$ 8.000", "A 4 min (1,2 km)", "Viaje 18 min (7,0 km)", "Aceptar")
        assertEquals(Recognition.INCOMPLETA, r.recognition)
        assertFalse(r.isLikelyOffer)
        assertEquals("didi_negociacion_ambigua", r.rule)
    }

    @Test fun ganancias_noEsOferta() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p("Ganancias", "Esta semana", "$ 154.300", "32 viajes")
        assertEquals(Recognition.NO_ES_OFERTA, r.recognition)
    }

    @Test fun uberNoPasaPorEsteParser() {
        val uber = listOf("UberX", "$ 8.540", "A 4 min (1,2 km)", "Viaje de 18 min (9,3 km)", "Toca para aceptar")
        val didi = DidiOfferParser.parse(uber, DataSource.ACCESSIBILITY)
        // El parser DiDi puede leer patrones genéricos, pero el registro no lo usa para Uber.
        assertTrue(didi.notes.any { it.contains("DiDi beta") })
    }

    @Test fun chip_marcaBetaSiNoEstaVerificada() {
        assertEquals("Uber", OfferCopy.platformChip(RidePlatform.UBER))
        assertEquals("DiDi · beta", OfferCopy.platformChip(RidePlatform.DIDI))
    }
}
