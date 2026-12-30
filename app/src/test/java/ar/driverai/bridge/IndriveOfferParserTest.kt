package ar.driverai.bridge

import ar.driverai.bridge.engine.DataSource
import ar.driverai.bridge.engine.IndriveOfferParser
import ar.driverai.bridge.engine.OfferTextParser.Recognition
import ar.driverai.bridge.engine.RidePlatform
import ar.driverai.bridge.ui.OfferCopy
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Fixtures sintéticas de inDrive.
 *
 * **NO VALIDADAS con pantallas reales.** Hipótesis: precio del pasajero, recogida,
 * viaje, «Me interesa» / «Ofrecé tu tarifa» y botones de contraoferta.
 */
class IndriveOfferParserTest {
    private fun p(vararg f: String, src: DataSource = DataSource.ACCESSIBILITY) =
        IndriveOfferParser.parse(f.toList(), src)

    @Test fun fixturePublica_precioPasajeroYCamposSeparados() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p("inDrive", "$", "6.300", "Para buscar", "4 min", "1,1 km", "Con pasajero", "15 min", "5,9 km", "Me interesa")
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals(6300.0, r.offer.fare.value!!, 0.0)
        assertEquals(1.1, r.offer.pickupKm.value!!, 1e-9)
        assertEquals(5.9, r.offer.tripKm.value!!, 1e-9)
        assertTrue(r.notes.any { it.contains("NO VALIDADAS") })
        assertFalse(RidePlatform.INDRIVE.verified)
    }

    @Test fun ofreceTuTarifa_conViajeRotulado() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p("inDrive", "Ofrecé tu tarifa", "$ 6.500", "A 4 min (1,8 km)", "Viaje: 22 min (9,3 km)")
        assertEquals(Recognition.OFERTA, r.recognition)
        assertEquals(6_500.0, r.offer.fare.value!!, 0.0)
    }

    @Test fun contraofertas_noSeTomanComoTarifa() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p(
            "inDrive",
            "Ofrecé tu tarifa",
            "$ 6.500",
            "A 4 min (1,8 km)",
            "Viaje: 22 min (9,3 km)",
            "Contraoferta",
            "$ 7.150",
            "$ 7.800",
            "$ 8.450",
        )
        assertEquals(6_500.0, r.offer.fare.value!!, 0.0)
        assertTrue(r.notes.any { it.contains("Contraofertas visibles") || it.contains("precio del pasajero") })
        assertTrue(r.isLikelyOffer)
    }

    @Test fun listaDePedidos_quedaIncompleta() {
        // NO VALIDADO CON PANTALLAS REALES
        val r = p("inDrive", "Solicitudes de viaje", "$ 5.000", "$ 8.200", "$ 4.100")
        assertEquals(Recognition.INCOMPLETA, r.recognition)
        assertFalse(r.isLikelyOffer)
        assertEquals("indrive_lista_ambigua", r.rule)
    }

    @Test fun ganancias_noEsOferta() {
        val r = p("Ganancias", "Esta semana", "$ 70.000")
        assertEquals(Recognition.NO_ES_OFERTA, r.recognition)
    }

    @Test fun chip_indriveEsBeta() {
        assertEquals("inDrive · beta", OfferCopy.platformChip(RidePlatform.INDRIVE))
    }
}
